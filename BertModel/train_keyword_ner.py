import argparse
import json
import os
import random
import re
from dataclasses import dataclass
from typing import List, Tuple

import numpy as np
import pandas as pd
import torch
from sklearn.model_selection import train_test_split
from transformers import (
    AutoModelForTokenClassification,
    AutoTokenizer,
    DataCollatorForTokenClassification,
    Trainer,
    TrainingArguments,
)


LABELS = ["O", "B-PRODUCT", "I-PRODUCT", "B-SERVICE", "I-SERVICE"]
LABEL2ID = {v: i for i, v in enumerate(LABELS)}
ID2LABEL = {i: v for i, v in enumerate(LABELS)}


def set_seed(seed: int) -> None:
    random.seed(seed)
    np.random.seed(seed)
    torch.manual_seed(seed)
    torch.cuda.manual_seed_all(seed)


def split_keywords(cell: object) -> List[str]:
    if pd.isna(cell):
        return []
    s = str(cell).strip()
    if not s:
        return []
    parts = re.split(r"[，,;；\s]+", s)
    out = []
    seen = set()
    for p in parts:
        t = p.strip()
        if t and t not in seen:
            seen.add(t)
            out.append(t)
    return out


def collect_spans(text: str, keyword_list: List[str], label_type: str) -> List[Tuple[int, int, str]]:
    spans = []
    for kw in keyword_list:
        pattern = re.escape(kw)
        for m in re.finditer(pattern, text):
            spans.append((m.start(), m.end(), label_type))
    return spans


def spans_to_char_tags(text: str, product_keywords: List[str], service_keywords: List[str]) -> List[str]:
    char_tags = ["O"] * len(text)
    spans = []
    spans.extend(collect_spans(text, product_keywords, "PRODUCT"))
    spans.extend(collect_spans(text, service_keywords, "SERVICE"))

    spans.sort(key=lambda x: (-(x[1] - x[0]), x[0]))

    for start, end, label_type in spans:
        if start < 0 or end > len(text) or start >= end:
            continue
        if any(char_tags[i] != "O" for i in range(start, end)):
            continue
        char_tags[start] = f"B-{label_type}"
        for i in range(start + 1, end):
            char_tags[i] = f"I-{label_type}"
    return char_tags


@dataclass
class NERSample:
    text: str
    char_tags: List[str]


class KeywordNERDataset(torch.utils.data.Dataset):
    def __init__(self, samples: List[NERSample], tokenizer, max_len: int):
        self.samples = samples
        self.tokenizer = tokenizer
        self.max_len = max_len

    def __len__(self):
        return len(self.samples)

    def __getitem__(self, idx):
        sample = self.samples[idx]
        text = sample.text
        char_tags = sample.char_tags
        encoded = self.tokenizer(
            text,
            truncation=True,
            padding="max_length",
            max_length=self.max_len,
            return_offsets_mapping=True,
        )
        offsets = encoded.pop("offset_mapping")

        labels = []
        for (start, end), input_id in zip(offsets, encoded["input_ids"]):
            if start == end or input_id == self.tokenizer.pad_token_id:
                labels.append(-100)
                continue
            if start >= len(char_tags):
                labels.append(LABEL2ID["O"])
                continue

            label = "O"
            for ci in range(start, min(end, len(char_tags))):
                if not text[ci].isspace():
                    label = char_tags[ci]
                    break
            labels.append(LABEL2ID.get(label, LABEL2ID["O"]))

        item = {k: torch.tensor(v, dtype=torch.long) for k, v in encoded.items()}
        item["labels"] = torch.tensor(labels, dtype=torch.long)
        return item


def compute_metrics(eval_pred):
    logits, labels = eval_pred
    preds = np.argmax(logits, axis=-1)

    y_true = []
    y_pred = []
    for pred_row, label_row in zip(preds, labels):
        for p, l in zip(pred_row, label_row):
            if l == -100:
                continue
            y_true.append(l)
            y_pred.append(p)

    y_true = np.array(y_true)
    y_pred = np.array(y_pred)

    if len(y_true) == 0:
        return {"token_acc": 0.0, "token_f1": 0.0}

    token_acc = float((y_true == y_pred).mean())
    entity_mask_true = y_true != LABEL2ID["O"]
    entity_mask_pred = y_pred != LABEL2ID["O"]
    tp = float(np.sum((y_true == y_pred) & entity_mask_true))
    fp = float(np.sum((y_true != y_pred) & entity_mask_pred))
    fn = float(np.sum((y_true != y_pred) & entity_mask_true))

    precision = tp / (tp + fp + 1e-12)
    recall = tp / (tp + fn + 1e-12)
    f1 = 2 * precision * recall / (precision + recall + 1e-12)

    return {
        "token_acc": token_acc,
        "entity_precision": precision,
        "entity_recall": recall,
        "entity_f1": f1,
    }


def build_samples(df: pd.DataFrame, text_col: str, product_col: str, service_col: str) -> List[NERSample]:
    samples = []
    for _, row in df.iterrows():
        text = "" if pd.isna(row.get(text_col)) else str(row.get(text_col)).strip()
        if not text:
            continue
        pkw = split_keywords(row.get(product_col))
        skw = split_keywords(row.get(service_col))
        char_tags = spans_to_char_tags(text, pkw, skw)
        samples.append(NERSample(text=text, char_tags=char_tags))
    return samples


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--excel_path", type=str, default="BertModel/train.xlsx")
    parser.add_argument("--text_col", type=str, default="text")
    parser.add_argument("--product_col", type=str, default="product_keywords")
    parser.add_argument("--service_col", type=str, default="service_keywords")
    parser.add_argument("--model_name", type=str, default="bert-base-chinese")
    parser.add_argument("--output_dir", type=str, default="BertModel/saved_model/keyword_ner")
    parser.add_argument("--max_len", type=int, default=128)
    parser.add_argument("--batch_size", type=int, default=16)
    parser.add_argument("--epochs", type=int, default=5)
    parser.add_argument("--lr", type=float, default=2e-5)
    parser.add_argument("--weight_decay", type=float, default=0.01)
    parser.add_argument("--warmup_ratio", type=float, default=0.1)
    parser.add_argument("--val_size", type=float, default=0.1)
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()

    set_seed(args.seed)
    os.makedirs(args.output_dir, exist_ok=True)

    df = pd.read_excel(args.excel_path)
    samples = build_samples(df, args.text_col, args.product_col, args.service_col)
    if len(samples) < 20:
        raise ValueError(f"Valid samples too few: {len(samples)}")

    idx = np.arange(len(samples))
    train_idx, val_idx = train_test_split(idx, test_size=args.val_size, random_state=args.seed, shuffle=True)
    train_samples = [samples[i] for i in train_idx]
    val_samples = [samples[i] for i in val_idx]

    tokenizer = AutoTokenizer.from_pretrained(args.model_name, use_fast=True)
    train_ds = KeywordNERDataset(train_samples, tokenizer, args.max_len)
    val_ds = KeywordNERDataset(val_samples, tokenizer, args.max_len)

    model = AutoModelForTokenClassification.from_pretrained(
        args.model_name,
        num_labels=len(LABELS),
        id2label=ID2LABEL,
        label2id=LABEL2ID,
    )

    training_args = TrainingArguments(
        output_dir=args.output_dir,
        learning_rate=args.lr,
        per_device_train_batch_size=args.batch_size,
        per_device_eval_batch_size=args.batch_size,
        num_train_epochs=args.epochs,
        weight_decay=args.weight_decay,
        warmup_ratio=args.warmup_ratio,
        eval_strategy="epoch",
        save_strategy="epoch",
        logging_steps=20,
        load_best_model_at_end=True,
        metric_for_best_model="eval_entity_f1",
        greater_is_better=True,
        report_to="none",
        seed=args.seed,
    )

    trainer = Trainer(
        model=model,
        args=training_args,
        train_dataset=train_ds,
        eval_dataset=val_ds,
        tokenizer=tokenizer,
        data_collator=DataCollatorForTokenClassification(tokenizer),
        compute_metrics=compute_metrics,
    )

    trainer.train()
    eval_metrics = trainer.evaluate()
    print("Final Eval:", eval_metrics)

    trainer.save_model(args.output_dir)
    tokenizer.save_pretrained(args.output_dir)
    with open(os.path.join(args.output_dir, "label_map.json"), "w", encoding="utf-8") as f:
        json.dump({"labels": LABELS, "label2id": LABEL2ID, "id2label": ID2LABEL}, f, ensure_ascii=False, indent=2)
    print(f"Model saved to: {args.output_dir}")


if __name__ == "__main__":
    main()
