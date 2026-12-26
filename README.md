<div align="center">

# GoodbyeDPI TR

**Android için yerel VPN tabanlı, rootsuz DPI atlatma uygulaması**

[![Sürüm](https://img.shields.io/badge/S%C3%BCr%C3%BCm-1.0.1--beta-10B981?style=flat-square)](https://github.com/onurrrk/GoodbyeDPI-Turkey-Android/releases/)
[![Platform](https://img.shields.io/badge/Platform-Android%205.0%2B-334155?style=flat-square)](#gereksinimler)
[![Lisans](https://img.shields.io/badge/Lisans-GPL%203.0-2563EB?style=flat-square)](LICENSE)
[![İndirmeler](https://img.shields.io/github/downloads/onurrrk/GoodbyeDPI-Turkey-Android/total.svg?style=flat-square&color=0EA5E9)](https://github.com/onurrrk/GoodbyeDPI-Turkey-Android/releases/)

[Kurulum](#kurulum) • [Özellikler](#özellikler) • [1.0.1-beta Yenilikleri](#101-beta-yenilikleri) • [Sorun Giderme](#sorun-giderme) • [Derleme](#derleme)

</div>

---

> [!NOTE]
> Root erişimi gerekmez. İlk bağlantıda Android’in yerel VPN iznini onaylamanız yeterlidir.

> [!IMPORTANT]
> Bu proje [cagritaskn/GoodbyeDPI-Turkey](https://github.com/cagritaskn/GoodbyeDPI-Turkey) çalışmasından esinlenilerek Android için bağımsız olarak geliştirilmiştir; Windows ve macOS sürümüyle resmi bir bağlantısı yoktur.

---

## Genel Bakış

GoodbyeDPI TR, Discord başta olmak üzere erişim engeli uygulanan site ve servislere **uzak bir VPN sunucusuna bağlanmadan** erişmek için geliştirilmiş hafif ve açık kaynaklı bir Android uygulamasıdır.

Tüm paket işleme süreci cihazınızın içinde gerçekleşir. İnternet hızınızı uzak sunucu tünelleriyle düşürmez, IP adresinizi değiştirmez ve herhangi bir kullanım günlüğü tutmaz. Bununla birlikte her ağda ve her internet servis sağlayıcısında aynı sonucu vereceği garanti edilmez.

---

## 1.0.1-beta Yenilikleri

- **Yenilenen Arayüz:** Koyu ve açık mod için modernleştirilmiş, sade ve okunaklı tasarım (`Plus Jakarta Sans` ve `JetBrains Mono` tipografisi).
- **Tablet ve Yatay Ekran Desteği:** Geniş ekranlarda bağlantı kadranını ve kontrol panelini yan yana sunan çift panelli düzen.
- **Canlı Trafik Göstergesi:** Anlık indirme/yükleme hızı, yönlendirme kapsamı ve aktif strateji bilgisini tek kartta takip edebilme.
- **Üst Çubuk Tema Geçişi:** Ayarlar ekranına girmeden tek dokunuşla koyu/açık tema değiştirme.
- **Otomatik `tun2socks` Derleme ve Bağlantı:** GitHub Actions derlemesinde gerçek yerel `tun2socks` motoru otomatik olarak derlenip APK’ya gömülür ve paket içi yerel kütüphane doğrulaması yapılır.
- **Kararlılık İyileştirmeleri:** Android 5.0’dan güncel sürümlere kadar çökme, izin, bildirim ve döndürme sorunları giderildi.

---

## Özellikler

| Özellik | Açıklama |
| --- | --- |
| **Akıllı Yönlendirme** | Varsayılan olarak yalnızca Discord (ve Canary/PTB) trafiğini yönlendirir; istenirse tüm cihaz trafiğine geçilebilir. Discord yüklü değilse otomatik olarak tüm uygulamalar kullanılır. |
| **Otomatik Strateji Seçimi** | Bağlantı sırasında Discord sunucularına deneme yapılarak ağınız için uygun TLS parçalama yöntemi otomatik belirlenir. |
| **Hızlı Ayarlar ve Widget** | Android 7.0+ Hızlı Ayarlar kutucuğu ve ana ekran widget’ı ile uygulamayı açmadan kontrol imkânı. |
| **Canlı Durum ve Bildirim** | Hız, veri kullanımı ve bağlantı süresini gerçek zamanlı gösteren bildirim ve ana ekran göstergesi. |
| **Tema Seçenekleri** | Sistem temasını takip etme, açık mod ve koyu mod desteği. |
| **Uyarlanabilir Düzen** | Telefon, katlanabilir cihaz ve tabletlerde dikey/yatay kesintisiz ekran geçişi. |

---

## Nasıl Çalışır ve Gizlilik

Uygulama, Android’in `VpnService` arayüzünü kullanarak seçilen trafiği cihaz içindeki yerel bir SOCKS5 sunucusuna aktarır ve HTTPS bağlantılarının ilk paketini (`TLS ClientHello`) parçalayarak DPI filtresini aşmayı dener.

- **Uzak sunucu yoktur:** Trafik üçüncü taraf bir sunucuya gitmez, IP adresiniz gizlenmez veya değişmez.
- **DNS yönlendirmesi:** Sorgular `77.88.8.8:1253` (Yandex) adresine gönderilir (şifrelenmemiş DNS).
- **QUIC engellemesi:** UDP 443 engellenerek uygulamaların TCP üzerinden bağlanması sağlanır.
- **IPv6 kapalıdır:** Tünel aktifken IPv6 yönlendirmesi devre dışı bırakılır.
- **Kayıt tutulmaz:** Uygulama hiçbir bağlantı, adres veya kullanım günlüğü saklamaz.

---

## Gereksinimler

| Bileşen | Destek |
| --- | --- |
| **İşletim Sistemi** | Android 5.0 (API 21) ve üzeri |
| **İşlemci Mimarileri** | `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` |
| **İzinler** | Yerel VPN izni (bağlantı anında) ve bildirim izni (Android 13+) |

---

## Kurulum

1. Güncel **`GoodbyeDPI-TR-1.0.1-beta.apk`** dosyasını [Releases](https://github.com/onurrrk/GoodbyeDPI-Turkey-Android/releases/) sayfasından indirin ve kurun.
2. Uygulamayı açın, ortadaki kadran düğmesine dokunun ve Android’in VPN iznini onaylayın.
3. İsteğe bağlı olarak bildirim çubuğundaki Hızlı Ayarlar paneline **GoodbyeDPI** düğmesini veya ana ekrana widget’ı ekleyin.

### Kaldırma

Bağlantıyı kesip uygulamayı cihazdan kaldırmanız yeterlidir. Uygulama sistemin DNS ayarlarını kalıcı olarak değiştirmez.

---

## Arka Planda Kapanma Önlemi

Bazı Android üreticileri pil tasarrufu için arka plan servislerini durdurabilir. Bağlantı kendiliğinden kopuyorsa önce uygulamanın **Ayarlar > Pil kısıtlaması** seçeneğini etkinleştirin. Sorun devam ederse aşağıdaki marka ayarlarını uygulayın:

| Marka | Önerilen Ayar |
| --- | --- |
| **Samsung** | Uygulama bilgisi → Pil → **Kısıtlanmamış** |
| **Xiaomi / Redmi / POCO** | Uygulama bilgisi → **Otomatik başlatma** açık, Pil tasarrufu → **Kısıtlama yok** |
| **Huawei / Honor** | Ayarlar → Uygulama başlatma → GoodbyeDPI TR → **Elle yönet** (tümü açık) |
| **Oppo / Realme / OnePlus** | Uygulama bilgisi → Pil kullanımı → **Arka plan etkinliğine izin ver** |
| **Vivo** | Ayarlar → Pil → **Arka planda yüksek güç kullanımına izin ver** |
| **Diğer** | Uygulama bilgisi → Pil → **Kısıtlanmamış** |

---

## Sorun Giderme

- **Başka bir VPN açıldığında bağlantı kesiliyor:** Android aynı anda tek bir VPN servisine izin verir. Diğer VPN uygulamasını kapatıp tekrar bağlanın.
- **“Bağlantı doğrulanamadı” uyarısı:** Uygulama uygun stratejiyi otomatik olarak tekrar dener. Sorun sürerse farklı bir Wi-Fi veya mobil ağda deneyin.
- **“Tünel motoru (tun2socks) bu pakette yüklü değil” uyarısı:** Kullandığınız APK, `tun2socks` yerel motoru olmadan derlenmiş bir geliştirme çıktısıdır. Gerçek kullanım için APK’yı [Releases](https://github.com/onurrrk/GoodbyeDPI-Turkey-Android/releases/) sayfasından indirin veya GitHub Actions iş akışı (`Actions → APK → Run workflow`) ile derleyin.

---

## Güvenlik ve Kaynak Kod

Uygulamanın tüm kaynak kodu bu depoda açık olarak yer alır. Dağıtılan APK doğrudan GitHub Actions üzerinde kaynaktan derlenir ve adımlar [`.github/workflows/build.yml`](.github/workflows/build.yml) dosyasında incelenebilir. İndirdiğiniz APK’yı dilerseniz [VirusTotal](https://www.virustotal.com/gui/home/upload) üzerinden de kontrol edebilirsiniz.

---

## Derleme

### GitHub Actions ile (Önerilen)

Depoda **Actions → APK → Run workflow** adımını çalıştırdığınızda iş akışı sırasıyla:

1. [`xjasonlyu/tun2socks`](https://github.com/xjasonlyu/tun2socks) kaynağını `gomobile bind` ile Android kütüphanesine (`localrepo/tr/motor/tun2socks/1.0.4/tun2socks-1.0.4.aar`) derler.
2. Gradle yapılandırması yerel AAR dosyasını algılayarak yedek sınıfı devre dışı bırakır ve gerçek yerel motoru APK’ya ekler.
3. Çıktı APK’sının yerel `.so` kütüphanelerini içerdiğini doğrular.
4. `GoodbyeDPI-TR-1.0.1-beta.apk` dosyasını imzalayıp `v1.0.1-beta` sürümüne yükler.

Bunun için depo ayarlarında (**Settings → Secrets and variables → Actions**) aşağıdaki iki gizli değişken tanımlı olmalıdır:

| Değişken | İçerik |
| --- | --- |
| `KEYSTORE_BASE64` | İmza anahtar dosyasının (`.keystore`) Base64 biçimi |
| `KEYSTORE_PASS` | İmza anahtarının parolası |

Varsayılan anahtar adı (alias) **`goodbyedpi`** olarak ayarlıdır.

### Yerel Kabuk Betiği

Önceden derlenmiş `localrepo/tr/motor/tun2socks/1.0.4/tun2socks-1.0.4.aar` mevcutsa doğrudan `build.sh` betiği de `versionCode 2` ve `1.0.1-beta` sürümüyle kullanılabilir.

---

## Kullanılan Motor ve Lisans

- **Tünel Motoru:** [xjasonlyu/tun2socks v2.7.0](https://github.com/xjasonlyu/tun2socks/tree/v2.7.0) (MIT Lisansı — detaylar [THIRD_PARTY_LICENSES.txt](THIRD_PARTY_LICENSES.txt) dosyasındadır).
- **Uygulama Lisansı:** [GNU General Public License v3.0](LICENSE).

---

## Yasal Uyarı

> [!IMPORTANT]
> Bu uygulamanın kullanımından doğabilecek her türlü yasal sorumluluk kullanıcıya aittir. Yazılım yalnızca eğitim ve araştırma amaçlı olarak sunulmaktadır. Uygulama beta aşamasındadır ve çalışacağına dair hiçbir garanti verilmez.
