# 评论决策支持系统

一个面向评论数据分析、问题识别与运营辅助决策的系统。

本项目由以下部分组成：

- 本地 Python 预测服务：负责评论分类与关键词抽取
- Spring Boot 后端：负责数据管理、统计分析与接口服务
- Vue 前端：负责页面展示与交互
- 可选 LLM 能力：支持本地模型或 GPT 兼容接口生成综合洞察与改进建议

## 功能简介

- 评论导入与管理
- 情感 / 产品 / 服务标签预测
- 关键词抽取与风险主题分析
- 账号级综合洞察
- 基于本地模型或 GPT 的建议生成
- 基于反馈数据的模型刷新流程

## 项目结构

```text
backend/            Spring Boot 后端
frontend/           Vue 前端
predict_service.py  本地 Python 预测服务
BertModel/          本地模型与训练相关资源
```

## 技术栈

- 后端：Spring Boot、MyBatis、MySQL
- 前端：Vue 3、TypeScript、Vite
- 预测服务：FastAPI、PyTorch、Transformers
- 对象存储：Alibaba Cloud OSS（可选）

## 服务与端口

项目通常需要同时运行 3 个服务：

- Python 预测服务：`5000`
- Spring Boot 后端：`8080`
- Vue 前端：`5173`

## 快速开始

### 1. 安装依赖

前端依赖：

```powershell
npm --prefix .\frontend install
```

Python 依赖：

```powershell
pip install fastapi uvicorn pydantic torch transformers
```

Java 环境：

- JDK 21
- Maven

### 2. 配置环境变量

启动项目之前，需要先配置所需环境变量。

### 3. 启动项目

推荐使用项目自带脚本一键启动：

```powershell
powershell -ExecutionPolicy Bypass -File .\restart_services.ps1
```

也可以手动分别启动：

启动 Python 预测服务：

```powershell
python .\predict_service.py
```

启动后端：

```powershell
mvn -f .\backend\pom.xml spring-boot:run
```

启动前端：

```powershell
npm --prefix .\frontend run dev
```

## 访问地址

```text
前端：http://localhost:5173
后端：http://localhost:8080
预测服务：http://localhost:5000
```

## 配置说明

主要配置文件：

- `backend/src/main/resources/application.yml`

根目录已提供配置模板：

- `.env.example`

### 1. 数据库配置

`application.yml` 中对应内容：

```yaml
spring:
  datasource:
    url: ${DB_URL:jdbc:mysql://__DB_HOST__:3306/__DB_NAME__}
    driver-class-name: com.mysql.cj.jdbc.Driver
    username: ${DB_USERNAME:__DB_USERNAME__}
    password: ${DB_PASSWORD:__DB_PASSWORD__}
```

需要配置：

- `DB_URL`
- `DB_USERNAME`
- `DB_PASSWORD`

示例：

```powershell
$env:DB_URL="jdbc:mysql://127.0.0.1:3306/comment_decision_support"
$env:DB_USERNAME="your_db_user"
$env:DB_PASSWORD="your_db_password"
```

如果数据库还未初始化，可执行：

```powershell
mysql -u your_db_user -p < .\backend\sql\schema.sql
```

### 2. OSS 配置

`application.yml` 中对应内容：

```yaml
aliyun:
  oss:
    endpoint: ${ALIYUN_OSS_ENDPOINT:__ALIYUN_OSS_ENDPOINT__}
    bucketName: ${ALIYUN_OSS_BUCKET:__ALIYUN_OSS_BUCKET__}
    region: ${ALIYUN_OSS_REGION:__ALIYUN_OSS_REGION__}
```

需要配置：

- `ALIYUN_OSS_ENDPOINT`
- `ALIYUN_OSS_BUCKET`
- `ALIYUN_OSS_REGION`

### 3. LLM 配置

`application.yml` 中对应内容：

```yaml
app:
  llm:
    local:
      enabled: ${LOCAL_LLM_ENABLED:true}
      base-url: ${LOCAL_LLM_BASE_URL:__LOCAL_LLM_BASE_URL__}
      embedding-url: ${LOCAL_LLM_EMBEDDING_URL:__LOCAL_LLM_EMBEDDING_URL__}
      api-key: ${LOCAL_LLM_API_KEY:__LOCAL_LLM_API_KEY__}
      model: ${LOCAL_LLM_MODEL:__LOCAL_LLM_MODEL__}
    gpt:
      enabled: ${GPT_LLM_ENABLED:true}
      base-url: ${GPT_LLM_BASE_URL:__GPT_LLM_BASE_URL__}
      embedding-url: ${GPT_LLM_EMBEDDING_URL:__GPT_LLM_EMBEDDING_URL__}
      api-key: ${GPT_LLM_API_KEY:${LLM_API_KEY:__GPT_LLM_API_KEY__}}
      model: ${GPT_LLM_MODEL:${LLM_MODEL:__GPT_LLM_MODEL__}}
    insight:
      provider: ${INSIGHT_LLM_PROVIDER:gpt}
      allow-fallback: ${INSIGHT_LLM_ALLOW_FALLBACK:true}
```

#### 本地模型配置

- `LOCAL_LLM_BASE_URL`
- `LOCAL_LLM_API_KEY`
- `LOCAL_LLM_MODEL`

#### GPT / 远程模型配置

- `GPT_LLM_BASE_URL`
- `GPT_LLM_API_KEY`
- `GPT_LLM_MODEL`

#### 综合洞察模型选择

- `INSIGHT_LLM_PROVIDER`

可选值：

- `gpt`
- `local`
- `auto`

### 4. 本地预测服务配置

`application.yml` 中对应内容：

```yaml
app:
  llm:
    local-predict-url: ${LOCAL_PREDICT_URL:http://127.0.0.1:5000/predict}
```

需要配置：

- `LOCAL_PREDICT_URL`

## 如何准备模型文件

本仓库默认不直接附带完整训练权重文件。  
如果你想完整运行本项目中的预测与关键词抽取功能，需要先自行训练并放置模型文件。

### 1. 评论分类模型

评论分类部分使用的是多任务分类模型，用于同时完成：

- 情感分类
- 商品建议识别
- 服务建议识别

#### 训练源代码

- `BertModel/train_multitask_compare.py`

#### 训练数据

- `BertModel/train_total.xlsx`

#### 训练示例

```powershell
python .\BertModel\train_multitask_compare.py ^
  --data BertModel/train_total.xlsx ^
  --output-dir BertModel/experiments/final_compare_4models ^
  --models hfl/chinese-macbert-base ^
  --modes multitask ^
  --seeds 3407 ^
  --epochs 5 ^
  --batch-size 16
```

#### 训练输出

训练完成后，输出目录中通常会生成：

- 最佳多任务权重文件
- `model_config.json`
- `results_raw.csv`
- `results_summary.csv`

如果需要让 `predict_service.py` 直接读取训练结果，可以将生成的最佳权重复制到代码中指定的模型路径，或修改 `MULTITASK_MODEL_PATH`。

#### backbone 模型

训练或推理时，还需要准备 backbone 模型文件，例如：

- `hfl/chinese-macbert-base`
- `hfl/chinese-roberta-wwm-ext`

可通过以下方式准备：

- 提前下载到 Hugging Face 本地缓存
- 手动放入 `BertModel/model/...` 目录

如果缺少 backbone 文件，分类模型将无法正常加载。

### 2. 关键词识别模型

关键词识别模型用于抽取商品相关和服务相关的关键词片段。

#### 训练源代码

- `BertModel/train_keyword_ner.py`

#### 训练数据

- `BertModel/train_total.xlsx`

数据列要求：

- `text`
- `product_keywords`
- `service_keywords`

#### 训练示例

```powershell
python .\BertModel\train_keyword_ner.py ^
  --excel_path BertModel/train.xlsx ^
  --text_col text ^
  --product_col product_keywords ^
  --service_col service_keywords ^
  --model_name bert-base-chinese ^
  --output_dir BertModel/saved_model/keyword_ner
```

#### 训练输出

训练完成后，输出目录 `BertModel/saved_model/keyword_ner` 下通常会生成：

- `config.json`
- `tokenizer.json`
- `tokenizer_config.json`
- `vocab.txt`
- `model.safetensors`
- `label_map.json`

推理服务会直接读取这个目录，所以只要保留该目录结构即可。



## 当前运行逻辑

- 评论分类预测：走本地 Python 预测服务
- 文本生成：支持本地模型或 GPT 兼容接口
- 综合洞察：默认优先走 GPT，也可以切换到本地模型

## License

本项目当前使用 `MIT License`。
