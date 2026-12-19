import json
import os

art_dir = "/.aistudio/artifacts/brain/f9ef86fc-2241-4126-923d-f8d37da93306"
apk_path = os.path.join(art_dir, "LiquidFiles-v0.04-release.apk")
meta_path = f"{apk_path}.metadata.json"

meta = {
    "name": "LiquidFiles-v0.04-release",
    "path": "brain/f9ef86fc-2241-4126-923d-f8d37da93306/LiquidFiles-v0.04-release.apk",
    "size": os.path.getsize(apk_path) if os.path.exists(apk_path) else 0,
    "userFacing": True,
    "summary": "Liquid Files v0.04 release APK incorporating full file operations, WorkManager sync, dual-pane/tabs, Media3 exoplayer, multi-cloud, LAN shares, encrypted vault, app lock, and storage cleaner."
}

with open(meta_path, "w") as f:
    json.dump(meta, f, indent=2)

print("Created metadata for v0.04:", meta_path)
