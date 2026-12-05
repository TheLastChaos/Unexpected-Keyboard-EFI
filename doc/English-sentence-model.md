# English sentence correction model pack

The optional English pack uses the `gotutiyan/gec-bart-base` checkpoint with
the cached ONNX encoder and decoder. English input uses the checkpoint's
case-sensitive byte-level BPE tokenizer. The preview restores punctuation
and contractions from the model's tokenized training output.

[Download the complete English model ZIP (765.1 MiB)](https://github.com/TheLastChaos/Unexpected-Keyboard-EFI/releases/download/sentence-model-packs-v1/english-gec-bart-base.zip)

Open **EFI settings → Sentence corrections → Sentence model packs → English →
Import model pack** and choose the intact ZIP. For **Download model pack**, enter
the link above and the published SHA-256 below. Installation enables
**Sentence correction**. The current layout's explicit word dictionary sets
the correction language.
When it has no explicit dictionary, the keyboard uses the active Android input
subtype and then the primary device locale. Tags such as `en-US` and `en-GB`
select English and `cs-CZ` selects Czech. Each pack handles its own language.

## Attribution and license

`gotutiyan/gec-bart-base` is an English grammar-error correction checkpoint
published by gotutiyan under the MIT license. This pack converts the released
weights to ONNX and preserves the vocabulary and merges of revision
`bb878d72a696f9ea56d9854a27a48027e2eb3874`.
[Model card](https://huggingface.co/gotutiyan/gec-bart-base)
[Training repository and MIT license](https://github.com/gotutiyan/GEC-BART/blob/main/LICENSE)

The model reproduces Satoru Katsumata and Mamoru Komachi's 2020 paper
“Stronger Baselines for Grammatical Error Correction Using a Pretrained
Encoder-Decoder Model”. Its pretrained `facebook/bart-base` checkpoint is
credited to AI at Meta and listed under Apache-2.0.
[Paper](https://aclanthology.org/2020.aacl-main.83/)
[Pretrained checkpoint](https://huggingface.co/facebook/bart-base)

## Reproduce the pack on Windows

Run these PowerShell commands in the repository root with Python 3.13 and a JDK.
The conversion uses the publicly released Safetensors checkpoint and local CPU
export. The Android app uses the converted ONNX graphs directly.

```powershell
python -m pip install --target build/gec-dev/py --cache-dir build/gec-dev/pip-cache optimum-onnx==0.0.3 torch==2.7.1 transformers==4.55.4 onnx==1.18.0 onnxruntime==1.22.1
$env:PYTHONPATH = (Resolve-Path 'build/gec-dev/py').Path
$env:HF_HOME = Join-Path (Get-Location).Path 'build/gec-dev/hf'
$env:HF_HUB_DISABLE_XET = '1'
$env:PYTHONUTF8 = '1'
python -c "from optimum.exporters.onnx import main_export; main_export('gotutiyan/gec-bart-base', 'build/gec-en-dev/onnx', task='text2text-generation-with-past', opset=17, revision='bb878d72a696f9ea56d9854a27a48027e2eb3874')"
```

Save the following as `build/gec-en-dev/onnx/model.properties`.

```properties
format=2
language=en
model=gotutiyan/gec-bart-base
revision=bb878d72a696f9ea56d9854a27a48027e2eb3874
authors=gotutiyan
license=MIT
source=https://huggingface.co/gotutiyan/gec-bart-base
```

Save `build/gec-en-dev/onnx/LICENSE.txt` with the MIT license and copyright
notice from the training repository, followed by attribution to
`facebook/bart-base` and the Apache-2.0 license text.
[MIT license](https://github.com/gotutiyan/GEC-BART/blob/main/LICENSE)
[Apache-2.0 license](https://www.apache.org/licenses/LICENSE-2.0.txt)

Create the ZIP with these eight files at its root. The model and generation
configurations carry the checkpoint's architecture and token IDs.

```powershell
jar --create --no-manifest --file build/gec-en-dev/english-gec-bart-base.zip -C build/gec-en-dev/onnx model.properties -C build/gec-en-dev/onnx config.json -C build/gec-en-dev/onnx generation_config.json -C build/gec-en-dev/onnx encoder_model.onnx -C build/gec-en-dev/onnx decoder_model_merged.onnx -C build/gec-en-dev/onnx vocab.json -C build/gec-en-dev/onnx merges.txt -C build/gec-en-dev/onnx LICENSE.txt
(Get-FileHash -Algorithm SHA256 -LiteralPath 'build/gec-en-dev/english-gec-bart-base.zip').Hash
```

The published ZIP is 802,267,057 bytes (765.1 MiB) with SHA-256
`c50027df7edb67c42110073b71932169f3be76335e666627c53d121ad3c7964e`.
ZIP timestamps can lead to different hashes on another run.

## Verify the export

The pinned Windows export produced a maximum cached-decoder validation
difference of about `3.22e-5` from PyTorch on the checked tensor. The offline
CPU smoke test returned identical generated token IDs through the cached
ONNX decoder and the reference Transformers checkpoint on four fixtures with
four beams. The test included subject–verb agreement, articles, and already
correct punctuation. Android performance remains device-dependent.
