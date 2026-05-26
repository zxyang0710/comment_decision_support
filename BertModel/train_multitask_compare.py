import argparse
import json
import math
import random
import re
from copy import deepcopy
from dataclasses import dataclass
from pathlib import Path
from statistics import mean, pstdev
from typing import Dict, List, Optional, Tuple

import numpy as np
import pandas as pd
import torch
from sklearn.metrics import accuracy_score, f1_score
from sklearn.model_selection import train_test_split
from torch import nn
from torch.utils.data import DataLoader, Dataset
from transformers import AutoConfig, AutoModel, AutoTokenizer


# 三个任务的标签配置：列名 + 类别数
TASKS = {
    "emotion": {"label_col": "emotion_label", "num_labels": 3},
    "product": {"label_col": "product_label", "num_labels": 2},
    "service": {"label_col": "service_label", "num_labels": 2},
}


def set_seed(seed: int) -> None:
    # 固定随机性，保证多次实验可复现
    random.seed(seed)
    np.random.seed(seed)
    torch.manual_seed(seed)
    torch.cuda.manual_seed_all(seed)


def safe_model_name(model_name: str) -> str:
    return re.sub(r"[^0-9a-zA-Z._-]+", "_", model_name)


def parse_csv_list(raw: str) -> List[str]:
    return [x.strip() for x in raw.split(",") if x.strip()]


def parse_int_csv(raw: str) -> List[int]:
    return [int(x.strip()) for x in raw.split(",") if x.strip()]


def try_stratify_key(df: pd.DataFrame) -> Optional[pd.Series]:
    combo = (
        df["emotion_label"].astype(str)
        + "_"
        + df["product_label"].astype(str)
        + "_"
        + df["service_label"].astype(str)
    )
    if combo.value_counts().min() >= 2:
        return combo
    emo = df["emotion_label"].astype(str)
    if emo.value_counts().min() >= 2:
        return emo
    return None


def load_dataset(data_path: Path) -> pd.DataFrame:
    if not data_path.exists():
        raise FileNotFoundError(f"Dataset not found: {data_path}")
    if data_path.suffix.lower() in {".xlsx", ".xls"}:
        df = pd.read_excel(data_path)
    elif data_path.suffix.lower() == ".csv":
        df = pd.read_csv(data_path)
    else:
        raise ValueError("Only .xlsx/.xls/.csv are supported.")

    # 训练最小必需列：评论文本 + 三个任务标签
    required = ["text", "emotion_label", "product_label", "service_label"]
    missing = [c for c in required if c not in df.columns]
    if missing:
        raise ValueError(f"Dataset missing required columns: {missing}")

    df = df[required].copy()
    df["text"] = df["text"].fillna("").astype(str).str.strip()
    df = df[df["text"] != ""].copy()

    # 标签转数值并过滤非法值（例如超出类别范围）
    for task_name, cfg in TASKS.items():
        col = cfg["label_col"]
        df[col] = pd.to_numeric(df[col], errors="coerce").astype("Int64")
        df = df[df[col].isin(list(range(cfg["num_labels"])))].copy()

    for task_name, cfg in TASKS.items():
        col = cfg["label_col"]
        df[col] = df[col].astype(int)

    df = df.reset_index(drop=True)
    if len(df) < 100:
        raise ValueError("Dataset too small after cleaning (<100 rows).")
    return df


def build_splits(
    df: pd.DataFrame,
    val_ratio: float,
    test_ratio: float,
    seed: int,
) -> Dict[str, List[int]]:
    if not (0.0 < val_ratio < 1.0 and 0.0 < test_ratio < 1.0 and val_ratio + test_ratio < 1.0):
        raise ValueError("Invalid split ratios.")

    # 优先按三任务组合分层；如果样本不足，退化为按情感分层
    stratify_key = try_stratify_key(df)
    idx = np.arange(len(df))
    train_idx, temp_idx = train_test_split(
        idx,
        test_size=(val_ratio + test_ratio),
        random_state=seed,
        shuffle=True,
        stratify=stratify_key if stratify_key is not None else None,
    )

    temp_df = df.iloc[temp_idx].reset_index(drop=True)
    temp_key = try_stratify_key(temp_df)
    test_size_in_temp = test_ratio / (val_ratio + test_ratio)
    val_rel, test_rel = train_test_split(
        np.arange(len(temp_idx)),
        test_size=test_size_in_temp,
        random_state=seed,
        shuffle=True,
        stratify=temp_key if temp_key is not None else None,
    )

    val_idx = temp_idx[val_rel]
    test_idx = temp_idx[test_rel]
    return {
        "train": train_idx.tolist(),
        "val": val_idx.tolist(),
        "test": test_idx.tolist(),
    }


@dataclass
class EncodedBatch:
    input_ids: torch.Tensor
    attention_mask: torch.Tensor
    emotion: torch.Tensor
    product: torch.Tensor
    service: torch.Tensor


class MultiTaskDataset(Dataset):
    def __init__(self, texts: List[str], labels: Dict[str, List[int]], tokenizer, max_len: int):
        # 一次性把文本编码成张量，训练时直接取用
        tokenized = tokenizer(
            texts,
            truncation=True,
            padding="max_length",
            max_length=max_len,
            return_tensors="pt",
        )
        self.input_ids = tokenized["input_ids"]
        self.attention_mask = tokenized["attention_mask"]
        self.emotion = torch.tensor(labels["emotion"], dtype=torch.long)
        self.product = torch.tensor(labels["product"], dtype=torch.long)
        self.service = torch.tensor(labels["service"], dtype=torch.long)

    def __len__(self) -> int:
        return self.input_ids.shape[0]

    def __getitem__(self, idx: int) -> EncodedBatch:
        return EncodedBatch(
            input_ids=self.input_ids[idx],
            attention_mask=self.attention_mask[idx],
            emotion=self.emotion[idx],
            product=self.product[idx],
            service=self.service[idx],
        )


def collate_encoded(batch: List[EncodedBatch]) -> Dict[str, torch.Tensor]:
    return {
        "input_ids": torch.stack([x.input_ids for x in batch], dim=0),
        "attention_mask": torch.stack([x.attention_mask for x in batch], dim=0),
        "emotion": torch.stack([x.emotion for x in batch], dim=0),
        "product": torch.stack([x.product for x in batch], dim=0),
        "service": torch.stack([x.service for x in batch], dim=0),
    }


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


class FocalLoss(nn.Module):
    def __init__(self, gamma: float = 2.0, weight: Optional[torch.Tensor] = None):
        super().__init__()
        self.gamma = gamma
        self.weight = weight

    def forward(self, logits: torch.Tensor, targets: torch.Tensor) -> torch.Tensor:
        ce = nn.functional.cross_entropy(logits, targets, weight=self.weight, reduction="none")
        pt = torch.exp(-ce)
        return (((1 - pt) ** self.gamma) * ce).mean()


def load_backbone_model(model_name: str, local_files_only: bool):
    try:
        return AutoModel.from_pretrained(model_name, local_files_only=local_files_only)
    except ValueError as exc:
        if "torch to at least v2.6" not in str(exc):
            raise
        source_path = Path(model_name)
        if not source_path.exists():
            cache_root = Path.home() / ".cache" / "huggingface" / "hub"
            repo_dir = cache_root / ("models--" + model_name.replace("/", "--"))
            snapshots_dir = repo_dir / "snapshots"
            if snapshots_dir.exists():
                candidates = [p for p in snapshots_dir.iterdir() if p.is_dir()]
                if candidates:
                    candidates.sort(key=lambda p: p.stat().st_mtime, reverse=True)
                    source_path = candidates[0]
        config = AutoConfig.from_pretrained(str(source_path), local_files_only=True)
        backbone = AutoModel.from_config(config)
        state_path = source_path / "pytorch_model.bin"
        if not state_path.exists():
            raise
        state_dict = torch.load(state_path, map_location="cpu")
        backbone.load_state_dict(state_dict, strict=False)
        return backbone


class SingleTaskClassifier(nn.Module):
    def __init__(
        self,
        model_name: str,
        num_labels: int,
        local_files_only: bool,
        pooling: str = "cls_mean",
        head_type: str = "mlp",
        head_hidden_dim: int = 256,
        head_dropout: float = 0.2,
    ):
        super().__init__()
        self.backbone = load_backbone_model(model_name, local_files_only)
        hidden = self.backbone.config.hidden_size
        self.pooling = pooling
        feature_dim = hidden if pooling in {"cls", "mean"} else hidden * 2
        if head_type == "linear":
            self.classifier = LinearClassificationHead(feature_dim, num_labels, head_dropout)
        else:
            self.classifier = ClassificationHead(feature_dim, num_labels, head_hidden_dim, head_dropout)

    def encode(self, input_ids: torch.Tensor, attention_mask: torch.Tensor) -> torch.Tensor:
        outputs = self.backbone(input_ids=input_ids, attention_mask=attention_mask)
        cls = outputs.last_hidden_state[:, 0]
        mean = masked_mean_pool(outputs.last_hidden_state, attention_mask)
        if self.pooling == "cls":
            return cls
        if self.pooling == "mean":
            return mean
        return torch.cat([cls, mean], dim=-1)

    def forward(self, input_ids: torch.Tensor, attention_mask: torch.Tensor) -> torch.Tensor:
        feat = self.encode(input_ids, attention_mask)
        return self.classifier(feat)


class MultiTaskClassifier(nn.Module):
    def __init__(
        self,
        model_name: str,
        local_files_only: bool,
        pooling: str = "cls_mean",
        head_type: str = "mlp",
        head_hidden_dim: int = 256,
        head_dropout: float = 0.2,
    ):
        super().__init__()
        self.backbone = load_backbone_model(model_name, local_files_only)
        hidden = self.backbone.config.hidden_size
        self.pooling = pooling
        feature_dim = hidden if pooling in {"cls", "mean"} else hidden * 2
        head_cls = (
            (lambda num_labels: LinearClassificationHead(feature_dim, num_labels, head_dropout))
            if head_type == "linear"
            else (lambda num_labels: ClassificationHead(feature_dim, num_labels, head_hidden_dim, head_dropout))
        )
        self.head_emotion = head_cls(3)
        self.head_product = head_cls(2)
        self.head_service = head_cls(2)

    def encode(self, input_ids: torch.Tensor, attention_mask: torch.Tensor) -> torch.Tensor:
        outputs = self.backbone(input_ids=input_ids, attention_mask=attention_mask)
        cls = outputs.last_hidden_state[:, 0]
        mean = masked_mean_pool(outputs.last_hidden_state, attention_mask)
        if self.pooling == "cls":
            return cls
        if self.pooling == "mean":
            return mean
        return torch.cat([cls, mean], dim=-1)

    def forward(self, input_ids: torch.Tensor, attention_mask: torch.Tensor) -> Dict[str, torch.Tensor]:
        feat = self.encode(input_ids, attention_mask)
        return {
            "emotion": self.head_emotion(feat),
            "product": self.head_product(feat),
            "service": self.head_service(feat),
        }


def build_class_weights(labels: List[int], num_labels: int, device: torch.device) -> torch.Tensor:
    # 类别不均衡时给少数类更高权重
    counts = np.bincount(labels, minlength=num_labels).astype(np.float64)
    counts[counts == 0] = 1.0
    weights = counts.sum() / (num_labels * counts)
    return torch.tensor(weights, dtype=torch.float32, device=device)


def compute_metrics(y_true: List[int], y_pred: List[int]) -> Dict[str, float]:
    return {
        "macro_f1": float(f1_score(y_true, y_pred, average="macro", zero_division=0)),
        "accuracy": float(accuracy_score(y_true, y_pred)),
    }


def build_loss_fn(loss_name: str, weight: Optional[torch.Tensor], focal_gamma: float) -> nn.Module:
    if loss_name == "focal":
        return FocalLoss(gamma=focal_gamma, weight=weight)
    return nn.CrossEntropyLoss(weight=weight)


def save_history(run_dir: Path, history_rows: List[Dict]) -> None:
    if not history_rows:
        return
    pd.DataFrame(history_rows).to_csv(run_dir / "history.csv", index=False, encoding="utf-8-sig")


def evaluate_single(
    model: nn.Module,
    loader: DataLoader,
    task_name: str,
    device: torch.device,
) -> Dict[str, float]:
    model.eval()
    y_true: List[int] = []
    y_pred: List[int] = []
    label_key = task_name
    with torch.no_grad():
        for batch in loader:
            input_ids = batch["input_ids"].to(device)
            attention_mask = batch["attention_mask"].to(device)
            labels = batch[label_key].to(device)
            logits = model(input_ids=input_ids, attention_mask=attention_mask)
            pred = torch.argmax(logits, dim=-1)
            y_true.extend(labels.cpu().tolist())
            y_pred.extend(pred.cpu().tolist())
    return compute_metrics(y_true, y_pred)


def evaluate_multi(model: nn.Module, loader: DataLoader, device: torch.device) -> Dict[str, Dict[str, float]]:
    model.eval()
    result = {
        "emotion": {"y_true": [], "y_pred": []},
        "product": {"y_true": [], "y_pred": []},
        "service": {"y_true": [], "y_pred": []},
    }
    with torch.no_grad():
        for batch in loader:
            input_ids = batch["input_ids"].to(device)
            attention_mask = batch["attention_mask"].to(device)
            logits = model(input_ids=input_ids, attention_mask=attention_mask)
            for task in ["emotion", "product", "service"]:
                labels = batch[task].to(device)
                pred = torch.argmax(logits[task], dim=-1)
                result[task]["y_true"].extend(labels.cpu().tolist())
                result[task]["y_pred"].extend(pred.cpu().tolist())

    metrics: Dict[str, Dict[str, float]] = {}
    for task in ["emotion", "product", "service"]:
        metrics[task] = compute_metrics(result[task]["y_true"], result[task]["y_pred"])
    metrics["avg_macro_f1"] = {
        "value": float(
            (metrics["emotion"]["macro_f1"] + metrics["product"]["macro_f1"] + metrics["service"]["macro_f1"]) / 3.0
        )
    }
    return metrics


def run_single_task(
    model_name: str,
    task_name: str,
    datasets: Dict[str, MultiTaskDataset],
    args,
    device: torch.device,
    seed: int,
    run_dir: Path,
) -> Dict[str, float]:
    train_loader = DataLoader(
        datasets["train"],
        batch_size=args.batch_size,
        shuffle=True,
        num_workers=0,
        collate_fn=collate_encoded,
    )
    val_loader = DataLoader(
        datasets["val"],
        batch_size=args.batch_size,
        shuffle=False,
        num_workers=0,
        collate_fn=collate_encoded,
    )
    test_loader = DataLoader(
        datasets["test"],
        batch_size=args.batch_size,
        shuffle=False,
        num_workers=0,
        collate_fn=collate_encoded,
    )

    num_labels = TASKS[task_name]["num_labels"]
    label_col = TASKS[task_name]["label_col"]
    train_labels = [int(x) for x in args.train_df[label_col].tolist()]
    model = SingleTaskClassifier(
        model_name,
        num_labels,
        args.local_files_only,
        args.pooling,
        args.head_type,
        args.head_hidden_dim,
        args.head_dropout,
    ).to(device)
    class_weights = build_class_weights(train_labels, num_labels, device) if args.use_class_weights else None
    criterion = build_loss_fn(args.loss_name, class_weights, args.focal_gamma)
    optimizer = torch.optim.AdamW(model.parameters(), lr=args.lr, weight_decay=args.weight_decay)

    # 用验证集 Macro-F1 做 early stopping 和 best checkpoint 选择
    best_state = None
    best_score = -1.0
    bad_epochs = 0
    history_rows: List[Dict] = []

    for epoch in range(1, args.epochs + 1):
        model.train()
        total_loss = 0.0
        for batch in train_loader:
            optimizer.zero_grad(set_to_none=True)
            input_ids = batch["input_ids"].to(device)
            attention_mask = batch["attention_mask"].to(device)
            labels = batch[task_name].to(device)
            logits = model(input_ids=input_ids, attention_mask=attention_mask)
            loss = criterion(logits, labels)
            loss.backward()
            nn.utils.clip_grad_norm_(model.parameters(), args.max_grad_norm)
            optimizer.step()
            total_loss += loss.item()

        val_metrics = evaluate_single(model, val_loader, task_name, device)
        val_f1 = val_metrics["macro_f1"]
        avg_train_loss = total_loss / max(1, len(train_loader))
        print(
            f"[single][{model_name}][{task_name}][seed={seed}] "
            f"epoch={epoch} train_loss={avg_train_loss:.4f} val_macro_f1={val_f1:.4f}"
        )
        history_rows.append(
            {
                "mode": "single",
                "task": task_name,
                "model": model_name,
                "seed": seed,
                "epoch": epoch,
                "train_loss": avg_train_loss,
                "val_macro_f1": val_f1,
            }
        )

        if val_f1 > best_score:
            best_score = val_f1
            best_state = deepcopy(model.state_dict())
            bad_epochs = 0
        else:
            bad_epochs += 1
            if bad_epochs >= args.patience:
                break

    if best_state is None:
        best_state = deepcopy(model.state_dict())
    model.load_state_dict(best_state)
    test_metrics = evaluate_single(model, test_loader, task_name, device)

    ckpt_dir = run_dir / "checkpoints"
    ckpt_dir.mkdir(parents=True, exist_ok=True)
    torch.save(model.state_dict(), ckpt_dir / f"single_{task_name}_seed{seed}.pt")
    save_history(run_dir, history_rows)
    return {
        "macro_f1": test_metrics["macro_f1"],
        "accuracy": test_metrics["accuracy"],
        "val_best_macro_f1": best_score,
    }


def run_multitask(
    model_name: str,
    datasets: Dict[str, MultiTaskDataset],
    args,
    device: torch.device,
    seed: int,
    run_dir: Path,
) -> Dict[str, Dict[str, float]]:
    train_loader = DataLoader(
        datasets["train"],
        batch_size=args.batch_size,
        shuffle=True,
        num_workers=0,
        collate_fn=collate_encoded,
    )
    val_loader = DataLoader(
        datasets["val"],
        batch_size=args.batch_size,
        shuffle=False,
        num_workers=0,
        collate_fn=collate_encoded,
    )
    test_loader = DataLoader(
        datasets["test"],
        batch_size=args.batch_size,
        shuffle=False,
        num_workers=0,
        collate_fn=collate_encoded,
    )

    model = MultiTaskClassifier(
        model_name,
        args.local_files_only,
        args.pooling,
        args.head_type,
        args.head_hidden_dim,
        args.head_dropout,
    ).to(device)

    weight_emotion = (
        build_class_weights(args.train_df["emotion_label"].tolist(), 3, device) if args.use_class_weights else None
    )
    weight_product = (
        build_class_weights(args.train_df["product_label"].tolist(), 2, device) if args.use_class_weights else None
    )
    weight_service = (
        build_class_weights(args.train_df["service_label"].tolist(), 2, device) if args.use_class_weights else None
    )

    # 三个任务各自一个 CE loss，最后按权重加和
    c_emotion = build_loss_fn(args.loss_name, weight_emotion, args.focal_gamma)
    c_product = build_loss_fn(args.loss_name, weight_product, args.focal_gamma)
    c_service = build_loss_fn(args.loss_name, weight_service, args.focal_gamma)
    optimizer = torch.optim.AdamW(model.parameters(), lr=args.lr, weight_decay=args.weight_decay)

    best_state = None
    best_score = -1.0
    bad_epochs = 0
    history_rows: List[Dict] = []

    for epoch in range(1, args.epochs + 1):
        model.train()
        total_loss = 0.0
        for batch in train_loader:
            optimizer.zero_grad(set_to_none=True)
            input_ids = batch["input_ids"].to(device)
            attention_mask = batch["attention_mask"].to(device)
            logits = model(input_ids=input_ids, attention_mask=attention_mask)

            loss_emotion = c_emotion(logits["emotion"], batch["emotion"].to(device))
            loss_product = c_product(logits["product"], batch["product"].to(device))
            loss_service = c_service(logits["service"], batch["service"].to(device))
            loss = (
                args.loss_weight_emotion * loss_emotion
                + args.loss_weight_product * loss_product
                + args.loss_weight_service * loss_service
            )

            loss.backward()
            nn.utils.clip_grad_norm_(model.parameters(), args.max_grad_norm)
            optimizer.step()
            total_loss += loss.item()

        val_metrics = evaluate_multi(model, val_loader, device)
        val_f1 = val_metrics["avg_macro_f1"]["value"]
        avg_train_loss = total_loss / max(1, len(train_loader))
        print(
            f"[multitask][{model_name}][seed={seed}] "
            f"epoch={epoch} train_loss={avg_train_loss:.4f} val_avg_macro_f1={val_f1:.4f}"
        )
        history_rows.append(
            {
                "mode": "multitask",
                "task": "avg",
                "model": model_name,
                "seed": seed,
                "epoch": epoch,
                "train_loss": avg_train_loss,
                "val_macro_f1": val_f1,
            }
        )
        # 以三任务平均 Macro-F1 作为联合训练主指标
        if val_f1 > best_score:
            best_score = val_f1
            best_state = deepcopy(model.state_dict())
            bad_epochs = 0
        else:
            bad_epochs += 1
            if bad_epochs >= args.patience:
                break

    if best_state is None:
        best_state = deepcopy(model.state_dict())
    model.load_state_dict(best_state)
    test_metrics = evaluate_multi(model, test_loader, device)

    ckpt_dir = run_dir / "checkpoints"
    ckpt_dir.mkdir(parents=True, exist_ok=True)
    torch.save(model.state_dict(), ckpt_dir / f"multitask_seed{seed}.pt")
    save_history(run_dir, history_rows)

    return {
        "emotion": test_metrics["emotion"],
        "product": test_metrics["product"],
        "service": test_metrics["service"],
        "avg_macro_f1": {"value": test_metrics["avg_macro_f1"]["value"]},
        "val_best_avg_macro_f1": {"value": best_score},
    }


def summarize_rows(rows: List[Dict], value_col: str) -> Tuple[float, float]:
    values = [float(x[value_col]) for x in rows]
    if not values:
        return 0.0, 0.0
    if len(values) == 1:
        return values[0], 0.0
    return mean(values), pstdev(values)


def main():
    parser = argparse.ArgumentParser(description="Multi-task training + multi-model comparison")
    parser.add_argument("--data", type=str, default="BertModel/train_total.xlsx")
    parser.add_argument("--output-dir", type=str, default="BertModel/experiments/multitask_compare")
    parser.add_argument(
        "--models",
        type=str,
        default="bert-base-chinese,hfl/chinese-roberta-wwm-ext,hfl/chinese-macbert-base",
        help="Comma-separated model names",
    )
    parser.add_argument("--modes", type=str, default="single,multitask", help="single,multitask")
    parser.add_argument("--seeds", type=str, default="42,3407,2026")
    parser.add_argument("--max-len", type=int, default=128)
    parser.add_argument("--batch-size", type=int, default=16)
    parser.add_argument("--epochs", type=int, default=5)
    parser.add_argument("--patience", type=int, default=2)
    parser.add_argument("--lr", type=float, default=2e-5)
    parser.add_argument("--weight-decay", type=float, default=0.01)
    parser.add_argument("--max-grad-norm", type=float, default=1.0)
    parser.add_argument("--val-ratio", type=float, default=0.1)
    parser.add_argument("--test-ratio", type=float, default=0.1)
    parser.add_argument("--use-class-weights", action="store_true")
    parser.add_argument("--device", type=str, default="auto", choices=["auto", "cpu", "cuda"])
    parser.add_argument("--local-files-only", action="store_true")
    parser.add_argument("--loss-weight-emotion", type=float, default=1.0)
    parser.add_argument("--loss-weight-product", type=float, default=1.0)
    parser.add_argument("--loss-weight-service", type=float, default=1.0)
    parser.add_argument("--pooling", type=str, default="cls_mean", choices=["cls", "mean", "cls_mean"])
    parser.add_argument("--head-type", type=str, default="mlp", choices=["linear", "mlp"])
    parser.add_argument("--head-hidden-dim", type=int, default=256)
    parser.add_argument("--head-dropout", type=float, default=0.2)
    parser.add_argument("--loss-name", type=str, default="ce", choices=["ce", "focal"])
    parser.add_argument("--focal-gamma", type=float, default=2.0)
    args = parser.parse_args()

    # 命令行参数支持一次跑多个模型、多个seed、两种模式
    models = parse_csv_list(args.models)
    modes = parse_csv_list(args.modes)
    seeds = parse_int_csv(args.seeds)
    if not models:
        raise ValueError("No models provided.")
    if not modes:
        raise ValueError("No modes provided.")
    for mode in modes:
        if mode not in {"single", "multitask"}:
            raise ValueError(f"Invalid mode: {mode}")

    output_dir = Path(args.output_dir)
    output_dir.mkdir(parents=True, exist_ok=True)

    df = load_dataset(Path(args.data))
    print(f"Loaded dataset: {len(df)} rows")

    if args.device == "auto":
        device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    else:
        device = torch.device(args.device)
    print(f"Using device: {device}")

    all_rows: List[Dict] = []

    for seed in seeds:
        set_seed(seed)
        split_path = output_dir / f"splits_seed{seed}.json"
        # 切分落盘后复用，避免“切分变化”影响模型对比公平性
        if split_path.exists():
            splits = json.loads(split_path.read_text(encoding="utf-8"))
        else:
            splits = build_splits(df, args.val_ratio, args.test_ratio, seed)
            split_path.write_text(json.dumps(splits, ensure_ascii=False, indent=2), encoding="utf-8")

        train_df = df.iloc[splits["train"]].reset_index(drop=True)
        val_df = df.iloc[splits["val"]].reset_index(drop=True)
        test_df = df.iloc[splits["test"]].reset_index(drop=True)

        print(
            f"[seed={seed}] split: train={len(train_df)} val={len(val_df)} test={len(test_df)} "
            f"(saved: {split_path})"
        )

        for model_name in models:
            model_tag = safe_model_name(model_name)
            run_dir = output_dir / model_tag / f"seed_{seed}"
            run_dir.mkdir(parents=True, exist_ok=True)

            model_config = {
                "model_name": model_name,
                "pooling": args.pooling,
                "head_type": args.head_type,
                "head_hidden_dim": args.head_hidden_dim,
                "head_dropout": args.head_dropout,
                "loss_name": args.loss_name,
                "focal_gamma": args.focal_gamma,
                "max_len": args.max_len,
            }
            (run_dir / "model_config.json").write_text(json.dumps(model_config, ensure_ascii=False, indent=2), encoding="utf-8")

            tokenizer = AutoTokenizer.from_pretrained(model_name, local_files_only=args.local_files_only, use_fast=True)

            datasets = {
                "train": MultiTaskDataset(
                    train_df["text"].tolist(),
                    {
                        "emotion": train_df["emotion_label"].tolist(),
                        "product": train_df["product_label"].tolist(),
                        "service": train_df["service_label"].tolist(),
                    },
                    tokenizer,
                    args.max_len,
                ),
                "val": MultiTaskDataset(
                    val_df["text"].tolist(),
                    {
                        "emotion": val_df["emotion_label"].tolist(),
                        "product": val_df["product_label"].tolist(),
                        "service": val_df["service_label"].tolist(),
                    },
                    tokenizer,
                    args.max_len,
                ),
                "test": MultiTaskDataset(
                    test_df["text"].tolist(),
                    {
                        "emotion": test_df["emotion_label"].tolist(),
                        "product": test_df["product_label"].tolist(),
                        "service": test_df["service_label"].tolist(),
                    },
                    tokenizer,
                    args.max_len,
                ),
            }

            args.train_df = train_df
            # baseline：单任务分别训练
            if "single" in modes:
                for task in ["emotion", "product", "service"]:
                    result = run_single_task(
                        model_name=model_name,
                        task_name=task,
                        datasets=datasets,
                        args=args,
                        device=device,
                        seed=seed,
                        run_dir=run_dir / "single" / task,
                    )
                    row = {
                        "seed": seed,
                        "model": model_name,
                        "mode": "single",
                        "task": task,
                        "test_macro_f1": result["macro_f1"],
                        "test_accuracy": result["accuracy"],
                        "val_best_macro_f1": result["val_best_macro_f1"],
                    }
                    all_rows.append(row)

                single_avg = [x for x in all_rows if x["seed"] == seed and x["model"] == model_name and x["mode"] == "single"]
                avg_macro = sum(x["test_macro_f1"] for x in single_avg[-3:]) / 3.0
                all_rows.append(
                    {
                        "seed": seed,
                        "model": model_name,
                        "mode": "single",
                        "task": "avg",
                        "test_macro_f1": avg_macro,
                        "test_accuracy": math.nan,
                        "val_best_macro_f1": math.nan,
                    }
                )

            # 方法：三任务联合训练
            if "multitask" in modes:
                result = run_multitask(
                    model_name=model_name,
                    datasets=datasets,
                    args=args,
                    device=device,
                    seed=seed,
                    run_dir=run_dir / "multitask",
                )
                for task in ["emotion", "product", "service"]:
                    all_rows.append(
                        {
                            "seed": seed,
                            "model": model_name,
                            "mode": "multitask",
                            "task": task,
                            "test_macro_f1": result[task]["macro_f1"],
                            "test_accuracy": result[task]["accuracy"],
                            "val_best_macro_f1": result["val_best_avg_macro_f1"]["value"],
                        }
                    )
                all_rows.append(
                    {
                        "seed": seed,
                        "model": model_name,
                        "mode": "multitask",
                        "task": "avg",
                        "test_macro_f1": result["avg_macro_f1"]["value"],
                        "test_accuracy": math.nan,
                        "val_best_macro_f1": result["val_best_avg_macro_f1"]["value"],
                    }
                )

    # 汇总导出：原始结果 + 均值标准差结果
    raw_df = pd.DataFrame(all_rows)
    raw_csv = output_dir / "results_raw.csv"
    raw_df.to_csv(raw_csv, index=False, encoding="utf-8-sig")
    print(f"Saved raw results: {raw_csv}")

    summary_rows: List[Dict] = []
    grouped = raw_df.groupby(["model", "mode", "task"], dropna=False)
    for (model_name, mode, task), g in grouped:
        rows = g.to_dict(orient="records")
        m_f1, s_f1 = summarize_rows(rows, "test_macro_f1")
        valid_acc_rows = [x for x in rows if not pd.isna(x["test_accuracy"])]
        if valid_acc_rows:
            m_acc, s_acc = summarize_rows(valid_acc_rows, "test_accuracy")
        else:
            m_acc, s_acc = (math.nan, math.nan)
        summary_rows.append(
            {
                "model": model_name,
                "mode": mode,
                "task": task,
                "macro_f1_mean": m_f1,
                "macro_f1_std": s_f1,
                "accuracy_mean": m_acc,
                "accuracy_std": s_acc,
                "runs": len(rows),
            }
        )

    summary_df = pd.DataFrame(summary_rows).sort_values(by=["task", "macro_f1_mean"], ascending=[True, False])
    summary_csv = output_dir / "results_summary.csv"
    summary_df.to_csv(summary_csv, index=False, encoding="utf-8-sig")
    print(f"Saved summary results: {summary_csv}")

    avg_df = summary_df[summary_df["task"] == "avg"].sort_values(by="macro_f1_mean", ascending=False)
    if not avg_df.empty:
        best = avg_df.iloc[0]
        print(
            "\nBest by avg macro-F1:\n"
            f"model={best['model']} mode={best['mode']} "
            f"macro_f1_mean={best['macro_f1_mean']:.4f} std={best['macro_f1_std']:.4f}"
        )


if __name__ == "__main__":
    main()
