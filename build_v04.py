import os
import subprocess
import json
import shutil

print("Building release APK v0.04...")
res = subprocess.run(["./gradlew", ":app:assembleRelease", "--console=plain"], capture_output=True, text=True)
print("Gradle exit code:", res.returncode)
if res.returncode != 0:
    print(res.stdout[-1500:])
    print(res.stderr[-1500:])
    exit(1)

apk_src = "app/build/outputs/apk/release/app-release.apk"
art_dir = "/.aistudio/artifacts/brain/f9ef86fc-2241-4126-923d-f8d37da93306"
os.makedirs(art_dir, exist_ok=True)
apk_dst = os.path.join(art_dir, "LiquidFiles-v0.04-release.apk")
meta_dst = f"{apk_dst}.metadata.json"

shutil.copy(apk_src, apk_dst)
print("Copied APK to:", apk_dst, "Size:", os.path.getsize(apk_dst))

meta = {
    "name": "LiquidFiles-v0.04-release",
    "path": "brain/f9ef86fc-2241-4126-923d-f8d37da93306/LiquidFiles-v0.04-release.apk",
    "size": os.path.getsize(apk_dst),
    "userFacing": True,
    "summary": "Liquid Files v0.04 release APK incorporating full file operations, WorkManager sync, dual-pane/tabs, Media3 exoplayer, multi-cloud, LAN shares, encrypted vault, app lock, and storage cleaner."
}

with open(meta_dst, "w") as f:
    json.dump(meta, f, indent=2)

print("Created metadata at:", meta_dst)
