# AirTouch (bina camera)

Ultrasonic air-tap gestures se phone chalao. Speaker ~19 kHz tone bajata hai, mic Doppler
echo sunta hai — haath phone ki taraf aane/jaane se sidebands badalti hain. Koi camera nahi,
koi library/model nahi, koi audio record/save/bheja nahi jata. Java, min SDK 28.

## Use
1. APK install karo, mic allow karo.
2. **Pehle test screen**: "Test shuru karo" → calibration ke 2 second haath door rakho →
   haath phone ki taraf le jao. Graph me teal line peeli threshold line se upar jaani chahiye.
   Nahi ja rahi to **Auto-tune** (17.5–20 kHz me sabse saaf frequency khud chunta hai) aur
   sensitivity slider ghumao — code edit karne ki zaroorat nahi.
3. Accessibility me AirTouch ON karo. Android 13+ par greyed ho to:
   App info → ⋮ → Allow restricted settings.
4. "Background me chalao" — notification me mode aur hamesha dikhta **STOP** rahega.
5. Media volume badhao, headphones/Bluetooth audio hata do (app khud warn karta hai).

## Gestures
Air tap = haath phone ke mic/speaker ki taraf ek baar, phir wapas aur ek pal shaant.
1 second ki window me taps gine jaate hain.

| Gesture | SCROLL mode | SELECT mode |
|---|---|---|
| 1 air tap | scroll down | agla icon highlight |
| 2 air tap | scroll up | highlighted icon open |
| 3 air tap | SELECT mode | SCROLL mode |

Proximity sensor 1 second dhako: Back.

Scroll pehle accessibility scrollable node se, na mile to asli swipe gesture se.
Highlight accessibility overlay se banta hai, isliye "draw over apps" permission nahi chahiye.

## Sach baat / limits
Phone ka speaker/mic 19 kHz par kamzor hota hai. Range lagbhag 20–50 cm, shaant kamra
chahiye, aur kuch phones par ye theek se kaam hi nahi karta. Graph hi sach batayega:
haath hilane par teal line saaf uthti hai to chalega, nahi uthti to hardware ki limit hai.
Synthetic test me shaant halat motion ~0.06, kamzor echo (direct ka 0.8%) ~0.82 aaya,
default threshold 0.30 hai — lekin asli phone par echo kitni milegi, ye test se hi pata chalega.
Lagatar hilna (1.4s+) tap nahi gina jata, taaki galti se trigger na ho.

## Build
`./build.sh` (manual aapt2/javac/d8 pipeline, SDK 33, JDK 17)
