# Kotib — shaxsiy yordamchi (Android)

Infinix Hot 50 Pro+ (Android 14) uchun yozilgan shaxsiy ilova.

## Funksiyalar (v0.1)
- 💳 **Karta SMS'laridan harajat** — bank SMS'i kelganda summa, do'kon va karta ajratiladi, bildirishnomada kategoriya tanlanadi (Oziq-ovqat, Yo'l haqqi, Game club…). Tanlangan do'kon eslab qolinadi.
- 📥 Eski SMS'lardan 60 kunlik import, naqd harajatni qo'lda qo'shish
- ⏰ **Budilnik** — takrorlanadigan, qulflangan ekranda chiqadi, "5 daqiqa keyin"
- 📵 **Ilova limitlari** — kunlik daqiqa, ogohlantirish yoki bloklash
- 📍 **Joy eslatmalari** — joyga yetganda eslatadi (geofence)
- 📅 **Qo'shimcha ish kunlari** kalendari, oylik jami va summa
- 🎬 **Dam olish tavsiyalari** — qiziqishlar bo'yicha, har juma eslatma
- 🏠 **Bosh ekran vidjeti** — bugun/oy harajati, keyingi budilnik, "+ Harajat"

## APK olish
**GitHub orqali (tavsiya):** shu papkani GitHub repozitoriyga yuklang → Actions APK'ni o'zi yig'adi →
repozitoriyning **Releases** bo'limidan `Kotib.apk` ni telefonga yuklab o'rnating.

**Kompyuterda:** Android Studio'da oching → Build → Build APK(s).
Yoki terminalda: `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`

## O'rnatgandan keyin
Ilovada **Yana → Sozlamalar** bo'limidagi barcha ruxsatlarni bering.
Infinix (XOS) uchun: Sozlamalar → Ilovalar → Kotib → Batareya → "Cheklamaslik" va Auto-start yoqilgan bo'lsin.

## Texnik
Kotlin, Jetpack Compose (Material 3), Room, Play Services Location. minSdk 29, targetSdk 35.
Barcha ma'lumotlar faqat telefonda saqlanadi, internetga hech narsa yuborilmaydi.
