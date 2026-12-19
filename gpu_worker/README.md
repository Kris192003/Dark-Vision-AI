# Dark Vision AI — free GPU worker (no image API key)

This worker uses the public `stabilityai/sd-turbo` model through Hugging Face Diffusers. It does not call a paid image-generation API and does not require a Hugging Face token for public model access.

## Run it on Kaggle

1. Open [Kaggle Notebooks](https://www.kaggle.com/code).
2. Create a new notebook and set **Settings → Accelerator → GPU**.
3. Add this repository as a notebook input, or upload `kaggle_worker.py` and `requirements.txt`.
4. In a notebook cell, install dependencies:
   ```bash
   pip install -r /kaggle/input/<your-repo-folder>/gpu_worker/requirements.txt
   ```
   If you uploaded the two files directly, adjust the path accordingly.
5. Run the worker:
   ```bash
   python /kaggle/input/<your-repo-folder>/gpu_worker/kaggle_worker.py
   ```
6. Generated JPEGs and `manifest.jsonl` are saved under `/kaggle/working/dark_vision_wallpapers`. Download the output or save a notebook version to preserve it.

## Automatic cadence

While the notebook process is running, it scans the configured public RSS trend feeds and attempts one new wallpaper every 10 minutes. It remembers processed headlines in `seen_trends.json` so it does not repeatedly generate the same trend.

## Important free-tier limits

- A free GPU is not guaranteed to be available. Quotas, session duration and hardware availability are controlled by Kaggle and can change.
- The worker stops when the notebook session stops. It is not a 24/7 server and cannot guarantee generation every 10 minutes around the clock.
- Kaggle notebook scheduling is not a reliable substitute for a continuously running ten-minute worker.
- This first worker saves images as notebook outputs. It is not yet connected to the Android app's gallery or a deployed backend.
- RSS titles are used as broad inspiration only. The worker generates new artwork; it does not download or republish source images.
- Review the model's licence and each source's terms before commercial distribution.

## Model and software

- Model: `stabilityai/sd-turbo` (public model; model licence applies)
- Runtime: Python, PyTorch, Diffusers, CUDA GPU
- No paid image provider API key is used.
