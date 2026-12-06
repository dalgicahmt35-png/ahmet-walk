# ComfyUI workflow installation

Two real **ComfyUI API-format** workflow graphs are included in this folder:

- `human_i2v_api.json`
- `object_i2v_api.json`

Both use the official native Wan 2.2 TI2V 5B model and ComfyUI core nodes. The human/object distinction currently comes from mode-specific negative prompts; this is a shared general image-to-video model, **not** a specialized Wan-Animate character-transfer model. Do not expect perfect identity preservation or engineering-grade geometry from one photo.

## Model files

The official ComfyUI model package requires these files:

| File | ComfyUI folder |
|---|---|
| `wan2.2_ti2v_5B_fp16.safetensors` | `models/diffusion_models` |
| `umt5_xxl_fp8_e4m3fn_scaled.safetensors` | `models/text_encoders` |
| `wan2.2_vae.safetensors` | `models/vae` |

The included Colab notebook downloads these files automatically from the public Comfy-Org Hugging Face repositories.

## Run from Google Colab

Open `colab/Ahmet_AI_Studio_Colab.ipynb` in Google Colab, select **Runtime → Change runtime type → GPU**, then run the cells from top to bottom. The notebook clones this branch, installs ComfyUI and the backend, downloads model weights, starts both services, and opens the mobile PWA through Colab's authenticated port proxy.

A GPU runtime is required. The Wan 2.2 5B workflow is documented by ComfyUI as able to fit with native offloading on an 8 GB VRAM GPU, but actual speed and success depend on the GPU, RAM, disk and current Colab availability. Free GPU access is not guaranteed. The first model download is large (roughly 17 GB total) and the Colab runtime is temporary.

## API placeholders

The backend replaces these values recursively before queueing a job:

| Placeholder | Meaning |
|---|---|
| `__IMAGE__` | Uploaded ComfyUI image filename |
| `__PROMPT__` | User's motion prompt |
| `__SEED__` | Random integer seed |
| `__FRAMES__` | Duration × 24 fps + 1 |
| `__WIDTH__`, `__HEIGHT__` | Selected aspect-ratio dimensions |

The API currently allows only a 5-second proof-of-quality clip. Long-form 10–60 second scene assembly is not enabled yet.

## Quality and privacy

- Use non-sensitive test photos first.
- The Colab runtime and its temporary files disappear when the session ends.
- Do not share the Colab session or proxy URL.
- Generative video can alter faces, hands, logos and rigid object geometry. For exact mechanical animation, use the original CAD/3D model in Blender instead.
