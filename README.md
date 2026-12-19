# Screen Time Monitor

Chhoti Android app (koi library nahi, ~1-2 MB).

## Features
- Background service: screen ON hone ke baad har N minute par notification (N aap set karo, message bhi aap likho; `{min}` = minute)
- Screen 2 minute se zyada band rahe to timer reset (2 minute se kam par pause)
- Ghante-wise screen time record (bina limit ke history, SQLite)
- App-wise record: kaun sa app kab khula, kab band hua, kitni der chala
- Export / Import (JSON backup) aur "purana data hatao"
- Phone restart ke baad auto start

## GitHub Actions se APK banana (Termux me)
```
cd ScreenTime
git init -b main
git add .
git commit -m "screen time app"
git remote add origin https://github.com/<username>/<repo>.git
git push -u origin main
```
Phir GitHub repo -> Actions -> "Build APK" -> run complete hone par neeche Artifacts me `ScreenTime-apk` download karo, zip kholo aur `app-release.apk` install karo.

Agar release build me dikkat aaye, workflow me `assembleRelease` ko `assembleDebug` aur artifact path ko `app/build/outputs/apk/debug/*.apk` kar do.

## Pehli baar setup (app khol kar)
1. Notification permission Allow karo
2. "Usage access" dabao -> Screen Time ko ON karo (app-wise record ke liye)
3. "Battery" dabao -> Allow (taaki service kill na ho). Xiaomi/Vivo/Oppo par Autostart bhi ON karo
4. Minute aur message set karke Save dabao
