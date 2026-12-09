<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/banner-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/banner-light.svg">
    <img alt="Dinle: çevrimdışı EPUB okuyucu ve yapay sinir ağı tabanlı sesli kitap oynatıcı" src="docs/assets/banner-light.svg" width="100%">
  </picture>
</p>

<p align="center"><a href="README.md">English</a> &nbsp;·&nbsp; <b>Türkçe</b></p>

<p align="center">
  <a href="https://github.com/order-afk/dinle/releases/latest"><img alt="Son sürüm" src="https://img.shields.io/github/v/release/order-afk/dinle?style=flat&label=s%C3%BCr%C3%BCm&labelColor=383029&color=9A3F24"></a>
  <a href="LICENSE"><img alt="Lisans: GPL-3.0-or-later" src="https://img.shields.io/badge/lisans-GPL--3.0--or--later-6B5B4B?style=flat&labelColor=383029"></a>
  <img alt="Android 8.0+ (API 26+)" src="https://img.shields.io/badge/Android-8.0%2B%20%C2%B7%20API%2026%2B-4A6636?style=flat&labelColor=383029">
  <img alt="Ağ izni: 0" src="https://img.shields.io/badge/a%C4%9F%20izni-0-4A6636?style=flat&labelColor=383029">
  <img alt="16 KB sayfa boyutuna hizalı" src="https://img.shields.io/badge/sayfa%20boyutu-16%20KB%20hizal%C4%B1-5C544A?style=flat&labelColor=383029">
</p>

<p align="center"><i>Okumak için sakin bir köşe, size kitap okuyan bir ses.<br>Kitaplarınız, sesleriniz ve notlarınız telefonunuzdan çıkmaz.</i></p>

<p align="center">
  <a href="https://github.com/order-afk/dinle/releases/latest"><b>APK’yı indirin</b></a>
  &nbsp;·&nbsp; <a href="#kurulum">Doğrulama ve ses ekleme</a>
  &nbsp;·&nbsp; <a href="#kaynaktan-derleme">Kaynaktan derleme</a>
</p>

---

Dinle, kitabı sesli de okuyabilen bir EPUB okuyucudur. Ses, doğrudan telefonda çalışan yapay sinir ağı tabanlı bir
metinden konuşmaya (TTS) modelinden gelir. Duyduğunuz cümle sayfada o anda vurgulanır; böylece okumakla dinlemek
arasında gidip gelirken yerinizi kaybetmezsiniz. Türkçe ve İngilizce kitaplar için yapıldı, arayüzü de iki dili
konuşur.

GNU GPL sürüm 3 veya sonrası altında özgür yazılımdır. Ağ izni, hesabı ve analitiği yoktur.

## Ekran görüntüleri

<table align="center">
  <tr>
    <td align="center" valign="top" width="33%"><img src="docs/screenshots/01-now.png" width="260" alt="Şimdi sekmesi: Hamlet'i dinlemeye devam etme kartı, günlük dinleme hedefi halkası ve masanızdaki kitaplar"><br><sub><b>Şimdi</b><br>Kaldığınız yer, günün hedefi</sub></td>
    <td align="center" valign="top" width="33%"><img src="docs/screenshots/02-library.png" width="260" alt="Kitaplık sekmesi: durum filtreleri, kitap kapakları ve mini oynatıcı"><br><sub><b>Kitaplık</b><br>Kapak ya da sırt, filtreler, raflar</sub></td>
    <td align="center" valign="top" width="33%"><img src="docs/screenshots/03-reader.png" width="260" alt="Okuyucu: Hamlet'te okunan cümle satır satır vurgulanmış, altında dinleme denetimleri"><br><sub><b>Okuyucu</b><br>Duyduğunuz cümle vurgulanır</sub></td>
  </tr>
  <tr>
    <td align="center" valign="top"><img src="docs/screenshots/04-quotes.png" width="260" alt="Yer İmleri ve Alıntılar: biri notlu, Hamlet'ten iki alıntı"><br><sub><b>Yer İmleri ve Alıntılar</b><br>Notlarıyla saklanan cümleler</sub></td>
    <td align="center" valign="top"><img src="docs/screenshots/05-pronunciation.png" width="260" alt="Genel ve Kitaba göre sekmeleriyle telaffuz sözlüğü"><br><sub><b>Telaffuz sözlüğü</b><br>Bir adın okunuşunu bir kez öğretin</sub></td>
    <td align="center" valign="top"><img src="docs/screenshots/06-backup.png" width="260" alt="Yedekleme ve geri yükleme: .dinle.json ya da .dinle.zip dosyasına dışa aktarma veya ondan geri yükleme"><br><sub><b>Yedekleme ve geri yükleme</b><br>Tek dosya, dilediğiniz yerde</sub></td>
  </tr>
</table>

<sub>Görüntüler İngilizce arayüzle alındı; uygulama Türkçe arayüzle de gelir (Android 13+’ta uygulama dili telefonun
dilinden ayrı seçilebilir).</sub>

Uygulama üç sekmeden oluşur: **Şimdi · Kitaplık · Günlük**. Arayüz sistemin ayarını izler: telefon açık temadaysa
Kâğıt, koyu temadaysa Gece (yukarıdaki gibi). Okuyucunun kendi teması vardır: **Otomatik, Kâğıt, Sepya, Gece** ya da
**Siyah** (OLED ekranlar için saf siyah). Başlıklar ve kitap metni Literata ile dizilir; arayüz metni sistemin sans
yazı tipini kullanır.

## Gizlilik ve çevrimdışı güvence

Dinle’nin çevrimdışı olması bir ayar değil, yapısının gereğidir. Kapatılacak bir ağ kodu yoktur: manifest
`INTERNET` iznini hiç bildirmez, Media3’ün eklediği `ACCESS_NETWORK_STATE` de bilerek çıkarılmıştır. Uygulamanın
istediği izinlerin tamamı şunlardır:

| İzin | Neden var |
|---|---|
| `FOREGROUND_SERVICE` | Ekran kapalıyken oynatmanın bir medya hizmeti olarak sürmesi için. |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Android 14 ve sonrasının bu medya hizmeti için istediği hizmet türü. |
| `WAKE_LOCK` | Yalnızca oynatma, arabelleğe alma ya da hazırlık sürerken tutulan kısmi uyanık kalma kilidi; sentez cümlenin ortasında donmasın diye. |
| `POST_NOTIFICATIONS` | Denetimleriyle birlikte oynatma bildirimi (Android 13 ve sonrası önce size sorar). |

İstemedikleri: `INTERNET`, `ACCESS_NETWORK_STATE`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` ve
`MANAGE_EXTERNAL_STORAGE`. Kitaplar, ses paketleri ve yedekler sistemin dosya seçicisinden (Storage Access Framework)
geçer; uygulama yalnızca sizin seçtiğiniz dosyayı görür. Android’in kendi bulut yedeklemesi kapalıdır
(`allowBackup="false"`): yedek, ancak siz aldığınızda vardır.

Sürüm derlemesinde ayrıca `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` bulunur. Bunu AndroidX ekler ve uygulamanın
kendisi için tanımlar; yalnızca iç yayınları korur, hiçbir yetki vermez.

## Neler yapar

### İki ses, ikisi de telefonda

| | **Kalite** | **Eko** |
|---|---|---|
| Model | Supertonic 3 (int8, sherpa-onnx paketi) | Piper (VITS) |
| Örnekleme hızı | 44,1 kHz | 22,05 kHz |
| Sesler | Türkçe ve İngilizce konuşan tek modelde 10 ses | dil başına bir model, örneğin `tr_TR-fettah-medium` |
| İş parçacığı | 2; motor bellekte kaldıkça değişmez | 1, arka plan önceliğinde |
| Referans telefonda hız | RTF 0,37–0,49 (gerçek zamandan 2,0–2,7 kat hızlı) | daha hafif; yayımlanmış cihaz ölçümü yok |
| Önden okuma arabelleği | 20–60 sn | 8–20 sn |
| Ağırlık lisansı | BigScience OpenRAIL-M | sesin kendi `MODEL_CARD` dosyası |

RTF (gerçek zaman çarpanı), sentez süresinin ses süresine oranıdır; 1’in altı, sesin sizden önde gittiği anlamına
gelir. İki motor da sherpa-onnx ve içindeki ONNX Runtime ile çalışır. Aradaki tek kapı `EngineManager`’dır: bellekte
aynı anda yalnızca bir motor tutar ve her çıkarımı tek, ayrılmış bir iş parçacığında yürütür.

**Sesi bozmadan serin kalmak.** Önden okuma arabelleği, ısı bütçesinin ta kendisidir. `ResourceGovernor` saate değil
bu arabelleğe bakar: telefon ısındığında sentezi ritme sokar (en az 30 saniyelik ses birikmişken cümleler arasında
dinlenir); bunu duymazsınız. Akış adımlarını (5 → 4 → 3) yalnızca arabellek gerçekten tükenmek üzereyken azaltır ve
adım değişikliği modeli asla yeniden yüklemez. Sistem 30 saniye boyunca kritik ısı durumu bildirirse ve yüklü bir Eko
sesi varsa Dinle bir sonraki cümlede Eko’ya geçebilir (**Isınınca Eko’ya geç**); kendiliğinden geri dönmez. Ayrıca,
isteğe bağlı **Kaliteyi düşürerek pil tasarrufu yap** ayarı pil tasarrufunda, pil %20’nin altına indiğinde ya da
telefon ılıkken kaliteyi pil lehine düşürür.

### Okumak ve dinlemek bir arada

- **Vurgu kulağınızı izler.** Vurgulanan cümle, sesin yazıldığı anda değil, ilk karesi duyulduğu anda değişir. Bunu
  her 40 ms’de bir `AudioTrack.getTimestamp()` ile ölçer; Bluetooth gecikmesi de hesaba katılır. Vurgu metnin
  arkasına satır satır çizildiği için sayfa hiç yeniden dizilmez.
- **Sesi takip et.** Sayfa konuşmayla birlikte kayar; sayfayı elle sürüklediğinizde takip durur, **Sese dön** düğmesi
  sizi geri getirir.
- **Herhangi bir cümleye dokunun**, oradan başlasın. Yeriniz bölüm ve karakter konumu olarak kaydedilir; yazı tipi ya
  da boyutu değişse de kaybolmaz.
- **Anında geri sarma.** Az önce duyulan cümleler bellekte tutulur (`PlayedRing`); ◀ cümle ve 10 saniyeden uzun bir
  duraklamadan sonra devam etmek, modeli yeniden çalıştırmadan hemen çalar.
- **Sistem denetimleri.** Media3 oturumu bildirimi, kilit ekranını, Bluetooth ve kulaklık düğmelerini sağlar; ileri
  ve geri cümle cümle ilerler.
- **Uyku zamanlayıcısı** dakikayla, son saniyelerde sesi kısarak; ya da **Bölüm sonunda**. Hız ve cümleler arasındaki
  duraklama ayarlanabilir.

### Kitaplık, raflar ve Günlük

- Kapak ya da **sırt görünümü**; kapağı olmayan kitaplara sekiz bez renginden biriyle üretilmiş bir kapak verilir.
- Durum filtreleri (**Tümü, Okunuyor, Sırada, Bitti**), kendi raflarınız (bir kitap birden çok rafta durabilir) ve
  Türkçeyi doğru işleyen arama.
- **Günlük**, okuma ve dinleme dakikalarını ayrı sayar; günlük hedef halkası ve hoşgörülü bir seri tutar (ikisinden
  birinde bir dakika geçirdiğiniz her gün sayılır) ve bu yıl bitirdiklerinizi listeler. Hepsi yerel olarak Room’da
  durur.

### Yer imleri, alıntılar ve telaffuz

- **Bir cümleye uzun basın**: yer imi ekleyin ya da isteğe bağlı bir notla alıntı olarak saklayın. Kitabı sonradan
  silseniz bile alıntılar Günlük’te kalır. Aralarında arama yapabilir, onları **Düz metin (.txt)** ya da
  **Markdown (.md)** olarak paylaşım sayfasıyla veya seçtiğiniz bir dosyaya aktarabilirsiniz.
- **Telaffuz sözlüğü**, sese bir adı ya da sözcüğü nasıl söyleyeceğini öğretir: her dil için **Genel** kurallar ve
  yalnızca bir kitap için geçerli kurallar; kitap kuralı genel kuralı geçersiz kılar. Eşleştirme tam sözcük üzerinden
  ve Unicode’a duyarlı yapılır; *Hamlet* için yazılan kural *Hamlet’in*’i de yakalar. Türkçede büyük/küçük harf
  dönüşümü I → ı ve İ → i biçimindedir. Kurallar soldan sağa tek geçişte uygulanır ve kendi çıktısını bir daha okumaz.
  Yalnızca okunan metni değiştirirler: sayfadaki yazı ve kayıtlı her konum olduğu yerde kalır.
- Canlı önizleme **Yazılan** ile **Okunan**’ı yan yana gösterir; **Dinle** düğmesi, başka bir şey çalmıyorken cümleyi
  ayrı bir önizleme yolundan seslendirir.

### Yedekleme ve geri yükleme (1.3 ile geldi)

*Ayarlar → Genel → Yedekleme ve geri yükleme.*

- **`.dinle.json`** (varsayılan): kitaplık bilgileri, okuma yerleri, raflar ve durumlar, Günlük, yer imleri ve
  alıntılar, telaffuz kuralları ve tercihler. Kitaplar EPUB dosyalarının SHA-256 özetiyle (`contentHash`) tanınır;
  bu yüzden yedek bir telefondan ötekine taşınabilir.
- **`.dinle.zip`** (isteğe bağlı, **EPUB dosyalarını da ekle**): aynısı, artı EPUB dosyalarının kendileri. Ses
  paketleri asla dahil edilmez.
- **Geri yükleme birleştirir, silmez.** Hiçbir şey yazılmadan önce dosyada ne olduğunu bir önizlemede görürsünüz.
  Aynı kaydın iki kopyası farklıysa yenisi kazanır, yinelenen kayıtlar tanınır ve birleştirmenin tamamı tek bir
  veritabanı işlemidir: herhangi bir hatada bütünüyle geri alınır. `.dinle.zip` içindeki EPUB’lar önce geçici bir
  alana açılır, özetleriyle karşılaştırılır ve ancak işlem tamamlandıktan sonra yerine taşınır. Çalan bir kitap varsa
  önce duraklatılır.
- **EPUB bekleniyor.** Yeni bir telefonda bir `.dinle.json` geri yüklediğinizde her kitap, kayıtlı ilerlemesiyle (örneğin
  **%37 okundu**) ve **EPUB bekleniyor** rozetiyle görünür. Aynı dosyayı seçtiğinizde Dinle onu özetinden tanır ve
  yerinde bağlar: konumunuz, raflarınız, yer imleriniz ve kitap kurallarınız geri gelir. Başka bir dosya reddedilir.

## Nasıl çalışır

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/architecture-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/architecture-light.svg">
    <img alt="Dinle'nin akışı, tamamen uygulamanın korumalı alanında: sistem dosya seçicisinden gelen EPUB, saf Kotlin çekirdek, cihaz üstünde sinirsel TTS, AudioTrack ve Media3 ile oynatma, yerel depolama. INTERNET izni yok." src="docs/assets/architecture-light.svg" width="100%">
  </picture>
</p>

Şemadaki yol sırasıyla şudur: EPUB, sistem dosya seçicisiyle uygulamanın korumalı alanına girer; `:core` metni
çıkarır, temizler, cümlelere böler, konuşma için normalleştirir ve telaffuz kurallarını uygular. `EngineManager`
bellekteki tek motorla (Kalite ya da Eko) sesi üretir, `ResourceGovernor` hızını ayarlar. `AudioTrack` ve Media3
oturumu sesi çalar, vurguyu, Bluetooth ve kilit ekranı denetimlerini ve uyku zamanlayıcısını yönetir. Konumlar,
raflar, Günlük, alıntılar ve kurallar Room’da durur; yedekler yine yalnızca dosya seçiciden çıkar ve girer.

Kod iki modüle ayrılır:

- **`:core`**, `android.*` içe aktarması olmayan düz Kotlin/JVM’dir. EPUB’ı ayrıştırır, metni temizleyip cümlelere
  böler, konuşma için normalleştirir (sayılar, kısaltmalar, noktalı ve noktasız I) ve telaffuz kurallarını uygular.
  Normalleştirme yalnızca ayrı bir `speakText` yazar; görünen metin ve konumları asla kaymaz. Yedek biçimi de
  (`BackupJson`, birleştirme kuralları, arşiv denetimleri) burada, hiçbir JSON kütüphanesi kullanmadan yaşar.
- **`:app`**, Android’e ait her şeydir: arayüz için Jetpack Compose ve Material 3, depolama için Room (şema sürümü 4)
  ve DataStore, sentez için sherpa-onnx ve Dinle’nin kendi hattıyla beslenen, Media3 `MediaSessionService` üzerinden
  sisteme açılan bir `AudioTrack`. Oynatmanın tek sahibi `PlaybackEngine` adlı bir aktördür; atlama, hız ve ses
  değişikliklerinin hepsi aynı yeniden başlatma yolundan geçer.

Ayrıntılı tasarım [`docs/PLAN.md`](docs/PLAN.md) dosyasında, her sürümün tanımı [`docs/specs/`](docs/specs/)
klasöründedir (İngilizce).

## Kurulum

Dinle, **arm64-v8a** işlemcili ve **Android 8.0 (API 26) veya sonrası** çalışan bir telefon ister. APK yaklaşık
34 MB’tır.

1. [Son sürüm](https://github.com/order-afk/dinle/releases/latest) sayfasından `dinle-v1.3.0-release.apk` ve
   `dinle-v1.3.0-release.apk.sha256` dosyalarını indirin.
2. Kurmadan önce dosyayı doğrulayın:

   ```bash
   sha256sum -c dinle-v1.3.0-release.apk.sha256
   ```

   Çıktı `dinle-v1.3.0-release.apk: OK` olmalıdır. v1.3.0 için beklenen SHA-256:

   ```text
   ffa517ddb3a06f31817ee228bab9a644a4e69cd2f6f75b078e3d5b22e570d2b2
   ```

3. APK’yı telefonda açın ve Android sorduğunda kuruluma izin verin.

### Ses ekleme

Dinle sessiz gelir ve ağ izni olmadığı için ses indiremez. Ses paketini tarayıcınızla indirip uygulamaya siz
verirsiniz:

1. Dinle’de **Ayarlar → Ses paketlerini yönet**’i, ardından **İndirme sayfasını aç**’ı seçin. Tarayıcınızda
   sherpa-onnx’in [`tts-models`](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models) sürüm sayfası açılır.
2. Bir ya da birkaç paket indirin:
   - **Kalite:** `sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2` (Türkçe ve İngilizce, 10 ses).
   - **Eko:** Türkçe için bir `vits-piper-tr_TR-*` paketi (örneğin `vits-piper-tr_TR-fettah-medium.tar.bz2`), İngilizce
     için bir `vits-piper-en_*` paketi. Dil, adın başındaki `tr_` ya da `en_` önekinden anlaşılır.
3. **Sesler** ekranına dönüp **Ses ekle**’ye dokunun; **Ses paketi dosyası**nı (`.tar.bz2` ya da `.zip`) veya
   **Açılmış klasör**ü seçin.
4. Dinle paketi denetler, uygulamanın özel alanına kurar ve sesin lisansını gösterir. Lütfen okuyun.
5. **Ayarlar**’da varsayılan ses motorunu ve her dil için bir ses seçin, bir kitap açın ve oynatın.

## Kaynaktan derleme

JDK 17 veya sonrası (21 ile denendi), `android-37.1` platformu ve `36.1.0` derleme araçları kurulu bir Android SDK
gerekir; NDK gerekmez, yerel kod `app/libs/` içindeki hazır AAR’larla gelir. Gradle’a SDK’nın yerini `ANDROID_HOME`
ile ya da `sdk.dir=/android-sdk/yolu` satırını içeren bir `local.properties` dosyasıyla gösterin. Bağımlılık sürümleri
`gradle/libs.versions.toml` dosyasında sabitlenmiştir; aynı commit aynı uygulamayı üretir.

```bash
# Birim testleri: toplam 498; 126'sı :core, 372'si :app modülünde
./gradlew :core:test :app:testDebugUnitTest

# Lint
./gradlew :app:lintDebug

# Temiz bir sürüm derlemesi (R8 açık)
./gradlew :app:clean :app:assembleRelease -Pksp.incremental=false
```

Ardından sürüm APK’sını, her sürümün geçtiği denetimlerle sınayın:

```bash
APK=app/build/outputs/apk/release/app-release-unsigned.apk
BT=$ANDROID_HOME/build-tools/36.1.0

# Yerel kütüphanelerin 16 KB sayfa hizalaması
$BT/zipalign -c -P 16 -v 4 "$APK"

# Beklenen izinler: FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, WAKE_LOCK, POST_NOTIFICATIONS
# (ve AndroidX'in eklediği app.dinle.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION)
$BT/aapt2 dump permissions "$APK"

# Kurmadan önce kendi anahtarınızla imzalayın
$BT/apksigner sign --ks your-release-key.jks --out dinle.apk "$APK"
```

Cihaz testleri (Room geçişleri, DAO’lar, geri yüklemenin geri alınması) bir öykünücü ya da telefon ister:
`./gradlew :app:connectedDebugAndroidTest`. Anahtar depoları (`*.jks`, `*.keystore`) ve `local.properties` git
tarafından yok sayılır; bunları asla commit etmeyin.

Bu sayfadaki ekran görüntüleri [`scripts/frame_screenshots.py`](scripts/frame_screenshots.py) ile çerçevelendi;
ayrıntılar [`docs/screenshots/README.md`](docs/screenshots/README.md) dosyasında.

## Lisans ve teşekkür

Telif hakkı © Dinle katkıcıları. Dinle özgür yazılımdır: Özgür Yazılım Vakfı’nın yayımladığı GNU Genel Kamu
Lisansı’nın 3. sürümü ya da (dilediğiniz takdirde) daha sonraki bir sürümünün koşulları altında yeniden dağıtabilir
ve/veya değiştirebilirsiniz. Hiçbir garanti verilmez; tam metin için [`LICENSE`](LICENSE) dosyasına bakın.

Dinle başkalarının emeği üzerinde durur:

- k2-fsa’nın [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)’i (Apache-2.0) ve içindeki Microsoft
  [ONNX Runtime](https://github.com/microsoft/onnxruntime) (MIT).
- Piper seslerinin ardındaki fonemleştirici [piper-phonemize](https://github.com/csukuangfj/piper-phonemize) ve
  [espeak-ng](https://github.com/espeak-ng/espeak-ng) (GPL-3.0).
- Literata Project Authors’ın [Literata](https://github.com/googlefonts/literata) yazı tipi (SIL OFL 1.1); alt kümesi
  alınarak dört sabit stil hâlinde paketlendi.
- Google’ın Material Icons simgeleri (Apache-2.0); bir alt kümesi Android vektör çizimleri olarak yeniden çizildi.
- AndroidX, Jetpack Compose, Media3, Room, Kotlin ve kotlinx.coroutines (Apache-2.0); jsoup (MIT); Apache Commons
  Compress (Apache-2.0).

Tam sürümler, AAR indirme adresleri ve sağlama toplamları
[`app/src/main/assets/licenses.md`](app/src/main/assets/licenses.md) dosyasındadır; uygulama bunu
**Ayarlar → Lisanslar** altında da gösterir. Lisans metinleri İngilizcedir.

**Sesler Dinle’nin parçası değildir** ve onun lisansı kapsamına girmez. Supertonic 3 (Supertone Inc.) BigScience
OpenRAIL-M lisansıyla dağıtılır: gerçek kişilerin taklit edilmesini yasaklar ve üretilen sesi paylaştığınızda makine
üretimi olduğunu belirtmenizi ister. Her Piper sesi, veri kümesinin lisansını kendi `MODEL_CARD` dosyasında taşır:
`tr_TR-fettah-medium` CC0’dır; `tr_TR-dfki-medium` ise örneğin yalnızca ticari olmayan kullanıma açıktır.
