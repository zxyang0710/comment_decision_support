import pandas as pd

df = pd.read_csv("D:/000AAA_zxy/AAA_private/DeepLearning/Comment_Decision_Support/train.csv", encoding="latin1")
print(df.head())
df["text"] = df["text"].str.encode("latin1").str.decode("gbk", errors="ignore")
df.to_csv("train_utf8.csv", index=False, encoding="utf-8")
