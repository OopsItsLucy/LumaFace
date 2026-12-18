---
license: other
license_name: dinov3-license
license_link: https://huggingface.co/Wolala/picoet-mouth-models/blob/main/LICENSE-DINOV3.md
tags:
  - onnx
  - facial-tracking
  - pico4-pro
  - vrchat
  - vrcft
---

# PicoET-Enhance Whole-Mouth Models

Pretrained ONNX whole-mouth tracking models for [PicoET-Enhance](https://github.com/WolalaQAQ/PicoET-Enhance) PC Studio (PICO 4 Pro / PICO 4 Enterprise IR mouth camera).

## Current Default: `mouth50-lite-v2`

| Field | Value |
| --- | --- |
| Tag | `mouth50-lite-v2` |
| Files | `pico_mouth50_lite_v2.onnx` (22.04 MB), `pico_mouth50_lite_v2.json` (115 KB), `LICENSE-DINOV3.md` |
| Architecture | Zero-BatchNorm `ConvNeXt-Femto @ 256×256` (FP32, 384-d embeddings, 50 Unified Expressions channels) |
| Latency (RTX 4070 Ti SUPER · DirectML) | ~1.2 ms / frame |
| Latency (4-thread x86 CPU) | ~8.1 ms / frame (>100 fps) |
| Personal calibration | Supports 24-channel guided personal calibration (`FeatureHead` v2) in PC Studio |

### Usage

PC Studio downloads and verifies this model pack automatically when you click **Accept license and download default model (22 MB)** in the **Tracking** tab.

To import manually, place `pico_mouth50_lite_v2.onnx` and `pico_mouth50_lite_v2.json` in the same folder and select the `.onnx` file via **Choose file** in PC Studio.

### SHA-256 Checksums

```text
25d122eb8f5b880fd23c736fb6ea8018ee45c12237e00b8a86d14c653904999e  LICENSE-DINOV3.md
a7237fac46fc5ca6e1e1a75ff011224a00e551bc919b7fcaa148c7461c987882  pico_mouth50_lite_v2.json
9e357658935f57f3c3573abba783db047db155984d892e1b387a4de1287ac8a0  pico_mouth50_lite_v2.onnx
```

## License

The backbone architecture (`ConvNeXt-Femto`) is open-source (Apache-2.0 / MIT). Model weights were distilled from DINOv3-based teachers and are distributed under the terms of [`LICENSE-DINOV3.md`](LICENSE-DINOV3.md).
