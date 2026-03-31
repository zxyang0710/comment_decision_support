import os
# 必须在 import torch 之前设置，强制禁用 GPU，避免加载 CUDA DLL
os.environ["CUDA_VISIBLE_DEVICES"] = "-1"

import torch
from torch import nn
from transformers import BertTokenizer, BertModel
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel
import uvicorn

# --- 配置 ---
MODEL_NAME = "bert-base-chinese"
MODEL_PATH = "BertModel/model/bert-base-chinese"
# DEVICE = torch.device("cuda" if torch.cuda.is_available() else "cpu")
DEVICE = torch.device("cpu")

# --- 模型定义 (需与 Notebook 保持完全一致) ---
class BertClassifier(nn.Module):
    def __init__(self, model_name, num_labels):
        super().__init__()
        self.bert = BertModel.from_pretrained(model_name)
        hidden_size = self.bert.config.hidden_size
        self.dropout = nn.Dropout(0.1)
        self.classifier = nn.Linear(hidden_size, num_labels)

    def forward(self, input_ids, attention_mask):
        outputs = self.bert(input_ids=input_ids, attention_mask=attention_mask)
        cls_output = outputs.last_hidden_state[:, 0]
        cls_output = self.dropout(cls_output)
        logits = self.classifier(cls_output)
        return logits

# --- 加载模型 ---
print(f"Using device: {DEVICE}")
tokenizer = BertTokenizer.from_pretrained(MODEL_NAME) # 也可以用本地路径

def load_model(path, num_labels):
    model = BertClassifier(MODEL_NAME, num_labels)
    if os.path.exists(path):
        model.load_state_dict(torch.load(path, map_location=DEVICE))
        print(f"Loaded model from {path}")
    else:
        print(f"Warning: Model file {path} not found!")
    model.to(DEVICE)
    model.eval()
    return model

# 加载三个模型
model_emotion = load_model("BertModel/saved_model/emotion_best.pt", 3)
model_product = load_model("BertModel/saved_model/product_best.pt", 2)
model_service = load_model("BertModel/saved_model/service_best.pt", 2)

# --- API 定义 ---
app = FastAPI(title="Comment Prediction API")

class PredictRequest(BaseModel):
    content: str

class PredictResponse(BaseModel):
    emotion_label: int
    product_label: int
    service_label: int

@app.post("/predict", response_model=PredictResponse)
def predict(request: PredictRequest):
    if not request.content:
        raise HTTPException(status_code=400, detail="Content is empty")
    
    encoded = tokenizer(
        request.content,
        padding='max_length',
        truncation=True,
        max_length=128,
        return_tensors='pt'
    )
    
    input_ids = encoded["input_ids"].to(DEVICE)
    attention_mask = encoded["attention_mask"].to(DEVICE)
    
    with torch.no_grad():
        # 情感预测
        logits_e = model_emotion(input_ids, attention_mask)
        emotion_label = torch.argmax(logits_e, dim=-1).item()
        
        # 产品预测
        logits_p = model_product(input_ids, attention_mask)
        product_label = torch.argmax(logits_p, dim=-1).item()
        
        # 服务预测
        logits_s = model_service(input_ids, attention_mask)
        service_label = torch.argmax(logits_s, dim=-1).item()
        
    return {
        "emotion_label": emotion_label,
        "product_label": product_label,
        "service_label": service_label
    }

if __name__ == "__main__":
    uvicorn.run(app, host="0.0.0.0", port=5000)
