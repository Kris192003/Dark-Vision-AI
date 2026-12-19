import random
import re
import feedparser
import gradio as gr
import spaces
import torch
from diffusers import AutoPipelineForText2Image

MODEL_ID = "stabilityai/sd-turbo"
FEEDS = [
    "https://news.google.com/rss/search?q=AI+art+OR+digital+art&hl=en-IN&gl=IN&ceid=IN:en",
    "https://news.google.com/rss/search?q=anime+art+OR+fantasy+art&hl=en-IN&gl=IN&ceid=IN:en",
    "https://news.google.com/rss/search?q=space+OR+galaxy+OR+astronomy&hl=en-IN&gl=IN&ceid=IN:en",
    "https://news.google.com/rss/search?q=nature+landscape+art&hl=en-IN&gl=IN&ceid=IN:en",
]
RULES = {
    "Anime": ["anime", "manga"],
    "Nature": ["nature", "forest", "mountain", "ocean", "flower"],
    "Galaxy": ["space", "galaxy", "nebula", "planet", "cosmic"],
    "Cars": ["car", "supercar", "automotive", "racing"],
    "Fantasy": ["fantasy", "dragon", "mythical", "magic"],
    "Horror": ["horror", "gothic", "haunted"],
    "Technology": ["technology", "robot", "cyber", "futuristic"],
}

pipe = None

def get_pipe():
    global pipe
    if pipe is None:
        pipe = AutoPipelineForText2Image.from_pretrained(
            MODEL_ID, torch_dtype=torch.float16, variant="fp16"
        ).to("cuda")
        try:
            pipe.enable_attention_slicing()
        except Exception:
            pass
    return pipe

def latest_trend():
    entries = []
    for url in FEEDS:
        parsed = feedparser.parse(url)
        entries.extend(parsed.entries[:8])
    if not entries:
        return "Explore", "A mysterious luminous fantasy landscape"
    entry = random.choice(entries)
    title = (entry.get("title") or "Creative visual trend").strip()
    lower = title.lower()
    scores = {cat: sum(word in lower for word in words) for cat, words in RULES.items()}
    category = max(scores, key=scores.get)
    if scores[category] == 0:
        category = "Explore"
    return category, title

def build_prompt(category, title):
    clean = re.sub(r"[^a-zA-Z0-9 ,.'-]", " ", title)
    clean = re.sub(r"\\s+", " ", clean).strip()[:160]
    return (
        f"Original premium {category} smartphone wallpaper inspired by the broad topic {clean}. "
        "Portrait composition, dramatic cinematic lighting, crisp focal subject, "
        "rich refined colour palette, intricate visual detail, polished professional digital art. "
        "No text, no logo, no watermark. Do not copy any existing image, artist, or protected character."
    )

@spaces.GPU(duration=90)
def create_from_trend():
    category, title = latest_trend()
    prompt = build_prompt(category, title)
    image = get_pipe()(prompt, num_inference_steps=2, guidance_scale=0.0,
                       height=512, width=512).images[0]
    return image, category, title, prompt

with gr.Blocks(title="Dark Vision AI — Trend Wallpaper Demo") as demo:
    gr.Markdown("# Dark Vision AI\n### Free ZeroGPU demo — no image API key")
    gr.Markdown("Fetches a public RSS trend and creates an original wallpaper when you request one. Free GPU quota and queue limits apply.")
    generate = gr.Button("Create wallpaper from a current trend", variant="primary")
    image = gr.Image(label="Generated wallpaper", type="pil")
    category = gr.Textbox(label="Detected category")
    trend = gr.Textbox(label="Trend topic")
    prompt = gr.Textbox(label="Generation prompt", lines=4)
    generate.click(create_from_trend, outputs=[image, category, trend, prompt])

demo.queue()
demo.launch()
