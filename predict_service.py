import json
import os
from pathlib import Path
from typing import Dict, List, Optional

# Must be set before importing torch in some Windows environments
os.environ["CUDA_VISIBLE_DEVICES"] = "-1"

import torch
from torch import nn
import torch.nn.functional as F
from transformers import AutoConfig, AutoModel, AutoModelForTokenClassification, AutoTokenizer
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel
import uvicorn

# --- Config ---
MODEL_NAME = "hfl/chinese-roberta-wwm-ext"
MODEL_PATH = "BertModel/model/hfl_chinese-roberta-wwm-ext"
MULTITASK_MODEL_PATH = (
    "BertModel/experiments/final_compare_4models/"
    "hfl_chinese-roberta-wwm-ext/seed_3407/multitask/checkpoints/multitask_seed3407.pt"
)
MODEL_CONFIG_PATH = str(Path(MULTITASK_MODEL_PATH).resolve().parent.parent / "model_config.json")
KEYWORD_NER_PATH = "BertModel/saved_model/keyword_ner"
FEEDBACK_MEMORY_PATH = "BertModel/saved_model/feedback_memory.json"
MAX_LEN = 128
DEVICE = torch.device("cpu")
FEEDBACK_K = 3
FEEDBACK_SIM_THRESHOLD = 0.88


def resolve_roberta_snapshot_dir() -> Optional[str]:
    cache_root = Path.home() / ".cache" / "huggingface" / "hub" / "models--hfl--chinese-roberta-wwm-ext" / "snapshots"
    if not cache_root.exists():
        return None
    candidates = [p for p in cache_root.iterdir() if p.is_dir()]
    if not candidates:
        return None
    candidates.sort(key=lambda p: p.stat().st_mtime, reverse=True)
    return str(candidates[0])


def load_model_config() -> dict:
    default_cfg = {
        "pooling": "cls_mean",
        "head_type": "mlp",
        "head_hidden_dim": 256,
        "head_dropout": 0.2,
        "max_len": MAX_LEN,
    }
    cfg_path = Path(MODEL_CONFIG_PATH)
    if not cfg_path.exists():
        return default_cfg
    try:
        loaded = json.loads(cfg_path.read_text(encoding="utf-8"))
        if isinstance(loaded, dict):
            default_cfg.update(loaded)
    except Exception as exc:
        print(f"Warning: failed to load model config: {exc}")
    return default_cfg


def masked_mean_pool(last_hidden_state: torch.Tensor, attention_mask: torch.Tensor) -> torch.Tensor:
    mask = attention_mask.unsqueeze(-1).type_as(last_hidden_state)
    masked = last_hidden_state * mask
    denom = mask.sum(dim=1).clamp_min(1e-9)
    return masked.sum(dim=1) / denom


class ClassificationHead(nn.Module):
    def __init__(self, input_dim: int, num_labels: int, hidden_dim: int, dropout: float):
        super().__init__()
        self.net = nn.Sequential(
            nn.Dropout(dropout),
            nn.Linear(input_dim, hidden_dim),
            nn.GELU(),
            nn.Dropout(dropout),
            nn.Linear(hidden_dim, num_labels),
        )

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        return self.net(x)


class LinearClassificationHead(nn.Module):
    def __init__(self, input_dim: int, num_labels: int, dropout: float):
        super().__init__()
        self.net = nn.Sequential(
            nn.Dropout(dropout),
            nn.Linear(input_dim, num_labels),
        )

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        return self.net(x)


class MultiTaskClassifier(nn.Module):
    def __init__(self, model_name: str, pooling: str = "cls_mean", head_type: str = "mlp", head_hidden_dim: int = 256, head_dropout: float = 0.2):
        super().__init__()
        self.backbone = self._load_backbone(model_name)
        hidden_size = self.backbone.config.hidden_size
        self.pooling = pooling
        feature_dim = hidden_size if pooling in {"cls", "mean"} else hidden_size * 2
        head_cls = (
            (lambda num_labels: LinearClassificationHead(feature_dim, num_labels, head_dropout))
            if head_type == "linear"
            else (lambda num_labels: ClassificationHead(feature_dim, num_labels, head_hidden_dim, head_dropout))
        )
        self.head_emotion = head_cls(3)
        self.head_product = head_cls(2)
        self.head_service = head_cls(2)

    @staticmethod
    def _load_backbone(model_name: str):
        try:
            return AutoModel.from_pretrained(model_name, local_files_only=True)
        except ValueError as exc:
            if 'torch to at least v2.6' not in str(exc):
                raise
            config = AutoConfig.from_pretrained(model_name, local_files_only=True)
            backbone = AutoModel.from_config(config)
            state_path = Path(model_name) / 'pytorch_model.bin'
            if not state_path.exists():
                raise
            state_dict = torch.load(state_path, map_location='cpu')
            backbone.load_state_dict(state_dict, strict=False)
            return backbone

    def encode(self, input_ids, attention_mask):
        outputs = self.backbone(input_ids=input_ids, attention_mask=attention_mask)
        cls = outputs.last_hidden_state[:, 0]
        mean = masked_mean_pool(outputs.last_hidden_state, attention_mask)
        if self.pooling == "cls":
            return cls
        if self.pooling == "mean":
            return mean
        return torch.cat([cls, mean], dim=-1)

    def forward(self, input_ids, attention_mask):
        feat = self.encode(input_ids, attention_mask)
        return {
            "emotion": self.head_emotion(feat),
            "product": self.head_product(feat),
            "service": self.head_service(feat),
        }


print(f"Using device: {DEVICE}")
tokenizer = None

keyword_tokenizer = None
keyword_model = None
keyword_id2label: Dict[int, str] = {}

# lightweight "online learning" memory from user feedback
feedback_exact_map: Dict[str, dict] = {}
feedback_knn_entries: List[dict] = []


def resolve_backbone_source() -> str:
    if os.path.exists(MODEL_PATH):
        return MODEL_PATH
    snapshot_dir = resolve_roberta_snapshot_dir()
    if snapshot_dir:
        return snapshot_dir
    return MODEL_NAME


def load_main_tokenizer():
    source = resolve_backbone_source()
    try:
        return AutoTokenizer.from_pretrained(source, local_files_only=True, use_fast=True)
    except Exception as e:
        raise RuntimeError(
            f"Failed to load tokenizer from local source '{source}'. "
            f"Please make sure model files for '{MODEL_NAME}' exist locally."
        ) from e


MODEL_CFG = load_model_config()
MAX_LEN = int(MODEL_CFG.get("max_len", MAX_LEN))
tokenizer = load_main_tokenizer()


def load_multitask_model(path: str):
    model_source = resolve_backbone_source()
    model = MultiTaskClassifier(
        model_source,
        pooling=str(MODEL_CFG.get("pooling", "cls_mean")),
        head_type=str(MODEL_CFG.get("head_type", "mlp")),
        head_hidden_dim=int(MODEL_CFG.get("head_hidden_dim", 256)),
        head_dropout=float(MODEL_CFG.get("head_dropout", 0.2)),
    )
    if os.path.exists(path):
        model.load_state_dict(torch.load(path, map_location=DEVICE))
        print(f"Loaded model from {path}")
    else:
        print(f"Error: Model file {path} not found! Prediction will be unavailable.")
        return None
    model.to(DEVICE)
    model.eval()
    return model


multitask_model = load_multitask_model(MULTITASK_MODEL_PATH)


def load_keyword_ner_model():
    global keyword_tokenizer, keyword_model, keyword_id2label

    if not os.path.exists(KEYWORD_NER_PATH):
        print(f"Warning: Keyword NER model path not found: {KEYWORD_NER_PATH}")
        return

    try:
        keyword_tokenizer = AutoTokenizer.from_pretrained(KEYWORD_NER_PATH, use_fast=True)
        keyword_model = AutoModelForTokenClassification.from_pretrained(KEYWORD_NER_PATH)
        keyword_model.to(DEVICE)
        keyword_model.eval()

        raw_map = keyword_model.config.id2label or {}
        normalized = {}
        for k, v in raw_map.items():
            try:
                normalized[int(k)] = str(v)
            except Exception:
                pass
        keyword_id2label = normalized

        print(f"Loaded keyword NER model from {KEYWORD_NER_PATH}")
    except Exception as e:
        keyword_tokenizer = None
        keyword_model = None
        keyword_id2label = {}
        print(f"Warning: Failed to load keyword NER model: {e}")


def normalize_keyword_spans(spans: Optional[List[dict]]) -> List[dict]:
    if not spans:
        return []
    uniq = []
    seen = set()
    for s in spans:
        if not isinstance(s, dict):
            continue
        try:
            start = int(s.get("start"))
            end = int(s.get("end"))
        except Exception:
            continue
        if end <= start or start < 0:
            continue
        text = str(s.get("text") or "")
        type_val = str(s.get("type") or "").upper()
        if type_val not in {"PRODUCT", "SERVICE"}:
            continue
        key = (start, end, type_val)
        if key in seen:
            continue
        seen.add(key)
        uniq.append({"text": text, "start": start, "end": end, "type": type_val})
    uniq.sort(key=lambda x: (x["start"], x["end"]))
    return uniq


def encode_texts_batch(contents: List[str]) -> torch.Tensor:
    if not contents:
        hidden = multitask_model.backbone.config.hidden_size
        feature_dim = hidden if multitask_model.pooling in {"cls", "mean"} else hidden * 2
        return torch.empty((0, feature_dim), dtype=torch.float32)

    encoded = tokenizer(contents, padding=True, truncation=True, max_length=MAX_LEN, return_tensors="pt")
    input_ids = encoded["input_ids"].to(DEVICE)
    attention_mask = encoded["attention_mask"].to(DEVICE)
    with torch.no_grad():
        feats = multitask_model.encode(input_ids, attention_mask)
    return F.normalize(feats.detach().cpu(), p=2, dim=-1)


def rebuild_feedback_knn_index():
    global feedback_knn_entries
    if not feedback_exact_map:
        feedback_knn_entries = []
        return

    contents = list(feedback_exact_map.keys())
    embeddings = encode_texts_batch(contents)
    rebuilt = []
    for idx, content in enumerate(contents):
        rebuilt.append({
            "content": content,
            "embedding": embeddings[idx],
            "label": feedback_exact_map[content],
        })
    feedback_knn_entries = rebuilt


def load_feedback_memory():
    global feedback_exact_map, feedback_knn_entries
    if not os.path.exists(FEEDBACK_MEMORY_PATH):
        feedback_exact_map = {}
        feedback_knn_entries = []
        return
    try:
        with open(FEEDBACK_MEMORY_PATH, "r", encoding="utf-8") as f:
            data = json.load(f)
        raw_map = data.get("exact_map", {}) if isinstance(data, dict) else {}
        normalized = {}
        for content, label in raw_map.items():
            if not isinstance(content, str) or not isinstance(label, dict):
                continue
            normalized[content] = {
                "emotion_label": int(label.get("emotion_label", 1)),
                "product_label": int(label.get("product_label", 0)),
                "service_label": int(label.get("service_label", 0)),
                "keywords": normalize_keyword_spans(label.get("keywords")),
            }
        feedback_exact_map = normalized
        rebuild_feedback_knn_index()
        print(f"Loaded feedback memory: {len(feedback_exact_map)} samples")
    except Exception as e:
        feedback_exact_map = {}
        feedback_knn_entries = []
        print(f"Warning: failed to load feedback memory: {e}")


load_keyword_ner_model()
load_feedback_memory()

app = FastAPI(title="Comment Prediction API")


class PredictRequest(BaseModel):
    content: str


class KeywordSpan(BaseModel):
    text: str
    start: int
    end: int
    type: str


class PredictResponse(BaseModel):
    emotion_label: int
    product_label: int
    service_label: int
    keywords: List[KeywordSpan] = []


def extract_keywords(text: str) -> List[dict]:
    if keyword_model is None or keyword_tokenizer is None or not text:
        return []

    encoded = keyword_tokenizer(
        text,
        truncation=True,
        max_length=MAX_LEN,
        return_offsets_mapping=True,
        return_tensors="pt",
    )
    offsets = encoded["offset_mapping"][0].tolist()
    input_ids = encoded["input_ids"].to(DEVICE)
    attention_mask = encoded["attention_mask"].to(DEVICE)

    with torch.no_grad():
        logits = keyword_model(input_ids=input_ids, attention_mask=attention_mask).logits
        pred_ids = torch.argmax(logits, dim=-1)[0].tolist()

    spans: List[dict] = []
    active: Optional[dict] = None

    for pred_id, (start, end) in zip(pred_ids, offsets):
        if start == end:
            continue

        label = keyword_id2label.get(pred_id, "O")
        if not isinstance(label, str):
            label = str(label)

        if label == "O":
            if active is not None:
                active["text"] = text[active["start"]:active["end"]]
                if active["text"].strip():
                    spans.append(active)
                active = None
            continue

        if "-" not in label:
            continue

        tag, entity_type = label.split("-", 1)
        entity_type = entity_type.upper()

        if tag == "B":
            if active is not None:
                active["text"] = text[active["start"]:active["end"]]
                if active["text"].strip():
                    spans.append(active)
            active = {"start": start, "end": end, "type": entity_type}
        elif tag == "I":
            if active is not None and active["type"] == entity_type and start <= active["end"]:
                active["end"] = max(active["end"], end)
            else:
                if active is not None:
                    active["text"] = text[active["start"]:active["end"]]
                    if active["text"].strip():
                        spans.append(active)
                active = {"start": start, "end": end, "type": entity_type}

    if active is not None:
        active["text"] = text[active["start"]:active["end"]]
        if active["text"].strip():
            spans.append(active)

    uniq = []
    seen = set()
    for s in spans:
        key = (s["start"], s["end"], s["type"], s["text"])
        if key in seen:
            continue
        seen.add(key)
        uniq.append(s)

    return uniq


def predict_labels_batch(contents: List[str]) -> List[dict]:
    if not contents:
        return []
    encoded = tokenizer(contents, padding=True, truncation=True, max_length=MAX_LEN, return_tensors="pt")
    input_ids = encoded["input_ids"].to(DEVICE)
    attention_mask = encoded["attention_mask"].to(DEVICE)

    with torch.no_grad():
        logits = multitask_model(input_ids, attention_mask)

    emotions = torch.argmax(logits["emotion"], dim=-1).tolist()
    products = torch.argmax(logits["product"], dim=-1).tolist()
    services = torch.argmax(logits["service"], dim=-1).tolist()

    result = []
    for e, p, s in zip(emotions, products, services):
        result.append({"emotion_label": int(e), "product_label": int(p), "service_label": int(s)})
    return result


def apply_feedback_override(content: str, label: dict) -> dict:
    if not content or not feedback_knn_entries:
        return label

    query_embedding = encode_texts_batch([content])
    if query_embedding.size(0) == 0:
        return label
    query = query_embedding[0]

    scored = []
    for entry in feedback_knn_entries:
        sim = float(torch.dot(query, entry["embedding"]).item())
        scored.append((sim, entry))
    scored.sort(key=lambda item: item[0], reverse=True)

    neighbors = [(sim, entry) for sim, entry in scored[:FEEDBACK_K] if sim >= FEEDBACK_SIM_THRESHOLD]
    if not neighbors:
        return label

    def weighted_choice(key: str, default_val: int) -> int:
        votes: Dict[int, float] = {}
        for sim, entry in neighbors:
            value = int(entry["label"].get(key, default_val))
            votes[value] = votes.get(value, 0.0) + max(sim, 1e-6)
        return max(votes.items(), key=lambda item: (item[1], -item[0]))[0]

    best_sim, best_entry = neighbors[0]
    return {
        "emotion_label": weighted_choice("emotion_label", int(label.get("emotion_label", 1))),
        "product_label": weighted_choice("product_label", int(label.get("product_label", 0))),
        "service_label": weighted_choice("service_label", int(label.get("service_label", 0))),
        "keywords": normalize_keyword_spans(best_entry["label"].get("keywords")) if best_sim >= FEEDBACK_SIM_THRESHOLD else label.get("keywords", []),
    }


def predict_one(content: str) -> dict:
    label = predict_labels_batch([content])[0]
    if label["product_label"] == 1 or label["service_label"] == 1:
        label["keywords"] = extract_keywords(content)
    else:
        label["keywords"] = []
    return apply_feedback_override(content, label)


@app.post("/predict", response_model=PredictResponse)
def predict(request: PredictRequest):
    if not request.content:
        raise HTTPException(status_code=400, detail="Content is empty")
    if multitask_model is None:
        raise HTTPException(status_code=503, detail="Classification model file is missing.")
    return predict_one(request.content)


if __name__ == "__main__":
    uvicorn.run(app, host="0.0.0.0", port=5000)
