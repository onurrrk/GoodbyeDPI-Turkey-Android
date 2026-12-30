[![License](https://img.shields.io/badge/License-GPL%203.0-blue.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%205.0%2B-lightgrey.svg)](#gereksinimler)
[![Downloads](https://img.shields.io/github/downloads/onurrrk/GoodbyeDPI-Turkey-Android/total.svg)](https://github.com/onurrrk/GoodbyeDPI-Turkey-Android/releases/)

# GoodbyeDPI TR (Android)

Sürüm: **1.0.1-beta**

> [!NOTE]
> Root gerekmez. İlk bağlantıda Android’in VPN iznini vermek yeterlidir.

> [!IMPORTANT]
> Bu proje [cagritaskn/GoodbyeDPI-Turkey](https://github.com/cagritaskn/GoodbyeDPI-Turkey) projesinden esinlenerek yapılmıştır. O proje Windows ve macOS içindir; bu uygulama Android için ayrı bir çalışmadır ve onunla resmi bir bağlantısı yoktur.

## Özet

Discord ve diğer engelli site ve uygulamalara uzak bir VPN sunucusu kullanmadan erişmek için hazırlanmış, yerel VPN tabanlı bir DPI (Derin Paket İnceleme) atlatma uygulamasıdır. Her ağda ve her internet servis sağlayıcısında çalışacağı garanti edilemez.

## Nasıl çalışır?

Trafik, Android’in VPN arayüzü üzerinden cihazın içindeki bir SOCKS5 sunucusuna yönlendirilir. HTTPS bağlantılarının ilk paketi (TLS ClientHello) parçalanır. Uygun yöntem, Discord sunucularına deneme bağlantısı yapılarak otomatik seçilir.

- Uzak bir VPN sunucusu yoktur, IP adresi değişmez ve gizlenmez.
- DNS sorguları şifrelenmeden seçilen DNS sunucusuna gönderilir. Otomatik seçimde ilk olarak 77.88.8.8:1253 (Yandex) denenir. Otomatik seçimde Discord’a güvenli bağlantı kurulup sertifika doğrulanır; doğrulanamazsa sıradaki sunucu denenir. Yalnızca Discord modunda bu sunucu yalnızca Discord adresleri için kullanılır.
- QUIC (UDP 443) engellenir, uygulamalar TCP kullanır.
- Tünel açıkken IPv6 kapalıdır.
- Uygulama günlük (log) tutmaz.

## Özellikler

- Varsayılan olarak yalnızca Discord, istenirse tüm uygulamalar. Yalnızca Discord modunda Discord hem uygulamada hem tarayıcıda açılır; tarayıcıdaki diğer siteler için atlatma yapılmaz ve ağın kendi DNS sunucusu kullanılır.
- Hızlı ayar düğmesi (Android 7.0+) ve ana ekran widget’ı
- Hız ve veri kullanımını gösteren bildirim
- Sistem, açık ve koyu tema; açılış ekranı seçilen temaya uyar

## Gereksinimler

- Android 5.0 (API 21) ve üzeri
- arm64-v8a, armeabi-v7a, x86, x86_64

## Virüs ve veri güvenliği

Uygulamanın kaynak kodu bu depodadır. APK, GitHub Actions üzerinde kaynaktan derlenir; derleme adımları [build.yml](.github/workflows/build.yml) dosyasında görülebilir. APK ayrıca [VirusTotal](https://www.virustotal.com/gui/home/upload) üzerinden taranabilir.

## Kurulum

1. APK’yı [Releases](https://github.com/onurrrk/GoodbyeDPI-Turkey-Android/releases/) sayfasından indirip kurun.
2. Uygulamayı açın, ortadaki daireye dokunun ve VPN iznini verin.
3. İsteğe bağlı olarak hızlı ayarlar paneline **GoodbyeDPI** düğmesini ekleyin.

## Kaldırma

Bağlantıyı kesip uygulamayı telefondan kaldırmak yeterlidir. Uygulama telefonun DNS ayarlarını kalıcı olarak değiştirmez.

## Arka planda kapanma

Birçok Android cihaz, pil tasarrufu için arka plandaki uygulamaları kapatabilir. Bağlantı kendiliğinden kesiliyorsa önce uygulamanın ayarlar ekranındaki **Pil kısıtlamasını kaldır** seçeneği kullanılmalıdır. Sorun sürerse cihazın ayarlarından da izin verilmelidir. Menü adları modele ve sürüme göre değişebilir.

| Marka | Ayar |
| --- | --- |
| Samsung | Uygulama bilgisi > Pil > Kısıtlanmamış |
| Xiaomi, Redmi, POCO | Uygulama bilgisi > Otomatik başlatma açık, Pil tasarrufu > Kısıtlama yok |
| Huawei, Honor | Ayarlar > Uygulama başlatma > GoodbyeDPI TR için elle yönet, tüm seçenekler açık |
| Oppo, Realme, OnePlus | Uygulama bilgisi > Pil kullanımı > Arka plan etkinliğine izin ver |
| Vivo | Ayarlar > Pil > Arka planda yüksek güç kullanımına izin ver |
| Diğer | Uygulama bilgisi > Pil > Kısıtlanmamış |

## Sık karşılaşılan sorunlar

- **Başka bir VPN açılınca bağlantı kesiliyor:** Android aynı anda tek VPN’e izin verir. Diğer VPN kapatılıp yeniden bağlanılmalıdır.
- **“Bağlantı doğrulanamadı” yazıyor:** Uygulama otomatik olarak yeniden dener. Sorun sürerse farklı bir ağda denenebilir.

## Derleme

Depodaki **Actions > APK > Run workflow** adımı motoru kaynaktan derler, APK’yı üretir ve Releases sayfasına ekler. Bunun için depo ayarlarında iki gizli değişken tanımlı olmalıdır:

| Değişken | İçerik |
| --- | --- |
| `KEYSTORE_BASE64` | İmza anahtarının Base64 hali |
| `KEYSTORE_PASS` | İmza anahtarının parolası |

Anahtar adı `goodbyedpi` olmalıdır.

## Motor

Uygulama, [xjasonlyu/tun2socks v2.7.0](https://github.com/xjasonlyu/tun2socks/tree/v2.7.0) motorunu kullanır. Motor MIT lisanslıdır; lisans metni [THIRD_PARTY_LICENSES.txt](THIRD_PARTY_LICENSES.txt) dosyasındadır.

## Lisans

Bu proje [GNU General Public License v3.0](LICENSE) ile lisanslanmıştır.

## Yasal Uyarı

> [!IMPORTANT]
> Bu uygulamanın kullanımından doğan her türlü yasal sorumluluk kullanan kişiye aittir. Uygulama yalnızca eğitim ve araştırma amaçlarıyla yazılmıştır; bu şartlar altında kullanıp kullanmamak kullanıcının kendi seçimidir. Uygulama beta aşamasındadır ve hiçbir garanti verilmez.
