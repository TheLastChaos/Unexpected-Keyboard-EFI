# Czech sentence correction model pack

The optional pack runs grammar error correction on the device. It uses the Czech
PDT model from UDPipe 1 to tokenize editor text and passes space-separated tokens
to the UFAL checkpoint. The Android app loads the pack's ONNX encoder and cached
decoder with ONNX Runtime. It uses four-beam decoding and a maximum of 256
WordPiece positions. The pack requires Android 7.0 or later and is available after
the device is unlocked.

[Download the complete Czech model ZIP (382.6 MiB)](https://github.com/TheLastChaos/Unexpected-Keyboard-EFI/releases/download/sentence-model-packs-v1/ufal-czech-gec.zip)

Open **EFI settings → Sentence corrections → Sentence model packs → Czech**.
Use **Import model pack** to select the intact ZIP. For **Download model pack**,
enter the HTTPS URL and the SHA-256 from the pack provider. The keyboard checks
that the pack is compatible with Czech, stores it in its private model
directory, and enables **Sentence correction** after installation. Inference
then works offline. You can disable the feature in keyboard settings.

Under **Word suggestions**, **Suggestion text size** sets the font and height of the
word and sentence areas. Under **Sentence corrections**, **Maximum sentence suggestions**
defaults to one. You
can request up to three distinct proposals from the same beam search. Tap a
sentence suggestion to apply it.

## Attribution and license

`transformer-base-geccc-mate` was developed by Seznam.cz and Charles University,
Faculty of Mathematics and Physics, Institute of Formal and Applied Linguistics.
The original model is distributed under CC BY-NC-SA 4.0. The ONNX graphs are a
format conversion of revision `86338eff14fd318c3e8875c911f0778563b4b3b7`.
[UFAL model card](https://huggingface.co/ufal/transformer-base-geccc-mate)

Petr Pechman, Milan Straka, Jana Straková, and Jakub Náplava. “Refining Czech GEC:
Insights from a Multi-Experiment Approach.” Text, Speech, and Dialogue (2026).
[Paper](https://arxiv.org/abs/2506.22402)

The pack includes the unchanged Czech PDT data file
`czech-pdt-ud-2.5-191206.udpipe` from the Universal Dependencies 2.5 UDPipe model
release by Milan Straka and Jana Straková. The data file and the converted
Czech checkpoint are distributed under CC BY-NC-SA 4.0 for noncommercial
use. UDPipe 1 execution code uses MPL 2.0. [UDPipe model release](https://hdl.handle.net/11234/1-3131),
[UDPipe source](https://github.com/ufal/udpipe),
[CC BY-NC-SA 4.0 legal code](https://creativecommons.org/licenses/by-nc-sa/4.0/legalcode.en)

## Reproduce the pack on Windows

Run these PowerShell commands in the repository root with Python 3.13 and a JDK.
They install conversion tools and store the checkpoint and export under
`build/gec-dev`. The app uses the converted graphs directly.

```powershell
python -m pip install --target build/gec-dev/py --cache-dir build/gec-dev/pip-cache optimum-onnx==0.0.3 torch==2.7.1 transformers==4.55.4 onnx==1.18.0 onnxruntime==1.22.1
$env:PYTHONPATH = (Resolve-Path 'build/gec-dev/py').Path
$env:HF_HOME = Join-Path (Get-Location).Path 'build/gec-dev/hf'
$env:HF_HUB_DISABLE_XET = '1'
$env:PYTHONUTF8 = '1'
python -c "from optimum.exporters.onnx import main_export; main_export('ufal/transformer-base-geccc-mate', 'build/gec-dev/onnx', task='text2text-generation-with-past', opset=17, revision='86338eff14fd318c3e8875c911f0778563b4b3b7')"
```

The exporter validates the graphs against the reference model. With the tested
dependencies, the largest logit difference was approximately `2.3e-5`.
The pack uses the full-precision `encoder_model.onnx` and
`decoder_model_merged.onnx`, alongside the exported `vocab.txt`.

Download the licensed Czech PDT data file from the pinned mirror and verify
its SHA-256 independently. [Czech PDT model mirror](https://github.com/jwijffels/udpipe.models.ud.2.5/tree/17d6bbfb7f138f9ba2cf04692f15d892becf0246/inst/udpipe-ud-2.5-191206)

```powershell
curl.exe -fL -o build/gec-dev/onnx/czech-pdt-ud-2.5-191206.udpipe https://raw.githubusercontent.com/jwijffels/udpipe.models.ud.2.5/17d6bbfb7f138f9ba2cf04692f15d892becf0246/inst/udpipe-ud-2.5-191206/czech-pdt-ud-2.5-191206.udpipe
(Get-FileHash -Algorithm SHA256 -LiteralPath 'build/gec-dev/onnx/czech-pdt-ud-2.5-191206.udpipe').Hash
curl.exe -fL -o build/gec-dev/onnx/LICENSE.txt https://creativecommons.org/licenses/by-nc-sa/4.0/legalcode.txt
```

The expected Czech PDT digest is
`8ced138bf1c2121cf03d2494f08c663a8b27b5218fb9c322064a7d943ba02266`.

Save these contents as `build/gec-dev/onnx/model.properties`.

```properties
format=1
model=ufal/transformer-base-geccc-mate
revision=86338eff14fd318c3e8875c911f0778563b4b3b7
authors=Seznam.cz and Charles University (Faculty of Mathematics and Physics, Institute of Formal and Applied Linguistics)
source=https://huggingface.co/ufal/transformer-base-geccc-mate
license=CC BY-NC-SA 4.0
udpipe=czech-pdt-ud-2.5-191206.udpipe
udpipe_source=https://hdl.handle.net/11234/1-3131
```

Create the ZIP and record its digest if you plan to install it over HTTPS.

```powershell
jar --create --no-manifest --file build/gec-dev/ufal-czech-gec.zip -C build/gec-dev/onnx model.properties -C build/gec-dev/onnx encoder_model.onnx -C build/gec-dev/onnx decoder_model_merged.onnx -C build/gec-dev/onnx vocab.txt -C build/gec-dev/onnx czech-pdt-ud-2.5-191206.udpipe -C build/gec-dev/onnx LICENSE.txt
(Get-FileHash -Algorithm SHA256 -LiteralPath 'build/gec-dev/ufal-czech-gec.zip').Hash
```

The published ZIP is 401,194,657 bytes (382.6 MiB) with SHA-256
`95ccf7d3a52df295ba45773446167ad275fc49f28ef1b16a88f7ef283209d45e`.
Timestamps in ZIP entries can produce a different archive hash on another run.

## Measure on Android

Use an ordinary text field and a sentence that produces a visible correction.
After a force stop and restart, type the first example for a cold sample, then
repeat for warm samples. The debug log tag `juloo.keyboard2` reports a
`Sentence suggestion cold/warm in ... ms` line when a result becomes
visible. These times include the 350 ms typing debounce. Android Studio's Memory
Profiler can track the keyboard process's peak while typing and applying a
suggestion. Record the device, Android version, screen configuration, and
whether the model was cold or warm.
