# ComfyUI workflow installation

The API now accepts an uploaded photo, motion prompt, mode, aspect ratio and a 5-second test duration, then submits a ComfyUI API-format workflow and polls its output.

## Required workflow files

Export two **API format** workflows from ComfyUI and save them as:

- `human_i2v_api.json` — human/character animation workflow.
- `object_i2v_api.json` — object/machine image-to-video workflow.

The files are intentionally not fabricated: ComfyUI node IDs and inputs differ by model and custom-node versions. A made-up graph would fail at runtime and could mislead the user.

## Required placeholders

Use these exact placeholder values in the relevant node inputs of each exported workflow:

| Placeholder | Meaning | JSON value type |
|---|---|---|
| `__IMAGE__` | Uploaded image filename for Load Image node | string |
| `__PROMPT__` | Positive motion prompt | string |
| `__SEED__` | Random seed | integer |
| `__FRAMES__` | Number of frames (5 seconds at 16 fps = 81) | integer |
| `__WIDTH__` | Width for selected aspect ratio | integer |
| `__HEIGHT__` | Height for selected aspect ratio | integer |

The backend replaces these placeholders recursively while preserving integer input types. If a workflow contains any placeholder that remains unresolved, the request is rejected.

## Workflow choice

- Human workflow: use a tested character-animation / image-to-video graph that accepts a reference image and a motion prompt. Wan-Animate is a candidate, but its exact installation and graph must be validated against the current ComfyUI custom-node and model versions.
- Object workflow: use a tested image-to-video graph with low motion strength and explicit geometry-preservation instructions. For exact mechanical motion, a CAD/3D source and Blender animation are preferable to generative video.

## Test before production

1. Start ComfyUI on a GPU-capable host with its API enabled.
2. Run each workflow directly in ComfyUI with a sample image.
3. Confirm it saves an MP4/WebM/MOV/MKV video in ComfyUI output.
4. Export API format, add placeholders, and save the files above.
5. Start the FastAPI backend and check `GET /api/engine/status`.
6. Submit a 5-second test from the mobile app.

Only the first 5-second test is enabled by the API. Longer clips require tested multi-shot orchestration and FFmpeg assembly, which is not enabled yet.
