#!/usr/bin/env bash
# 拉 phone 端两个不可进 git 的二进制依赖：sherpa-onnx AAR + Paraformer 模型。
set -euo pipefail
cd "$(dirname "$0")"

AAR=app/libs/sherpa-onnx-2.0.4.aar
MODEL=https://huggingface.co/csukuangfj/sherpa-onnx-paraformer-trilingual-zh-cantonese-en/resolve/main
ASSETS=app/src/main/assets/paraformer

mkdir -p app/libs "$ASSETS"

if [ ! -s "$AAR" ]; then
  echo "==> sherpa-onnx AAR (55MB)"
  curl -fL -o "$AAR" "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar"
fi

for f in model.int8.onnx tokens.txt; do
  if [ ! -s "$ASSETS/$f" ]; then
    echo "==> $f"
    curl -fL -o "$ASSETS/$f" "$MODEL/$f"
  fi
done

ls -l "$AAR" "$ASSETS"
