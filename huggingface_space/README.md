---
title: Dark Vision AI Trend Wallpaper Demo
emoji: 🪐
colorFrom: purple
colorTo: blue
sdk: gradio
sdk_version: 5.25.2
app_file: app.py
pinned: false
---
# Dark Vision AI — Hugging Face ZeroGPU demo

This is a small no-image-API-key demonstration. It fetches public RSS trend headlines and generates one original image when a person presses the button.

## Deploy
1. Create a Hugging Face account.
2. Create a new **Gradio Space** and choose the **ZeroGPU** hardware option.
3. Upload the files in this folder.
4. Wait for the Space to build, then open it and test generation.

No Hugging Face token or paid image API key is hard-coded in this demo. The public SD-Turbo model is downloaded from its model repository.

## Free-tier limits and what this does not do
- Hugging Face documents a 5-minute daily GPU quota for free accounts using ZeroGPU; unauthenticated usage has a smaller shared quota. Queueing and availability apply.
- This is on-demand generation, not an always-on worker. It does not automatically wake every ten minutes, and the free quota is far too small to promise six generations per hour all day.
- It is not yet connected to the Android app or the trend backend's gallery.
- SD-Turbo is a fast research model with quality/resolution limitations. Check the model licence and Stability AI terms before commercial use.
- RSS headlines are only inspiration. This demo creates new artwork and does not copy source images.

Official limits: https://huggingface.co/docs/hub/spaces-zerogpu
Model: https://huggingface.co/stabilityai/sd-turbo
