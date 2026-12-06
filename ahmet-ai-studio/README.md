# Ahmet AI Studio

Galaxy A17 öncelikli, telefonda uygulama gibi kullanılabilen fotoğraftan video stüdyosu.

## Mobil sürüm: 0.3.0

- Telefon ekranı için mobil öncelikli tasarım ve büyük dokunma alanları
- Android ana ekrana eklenebilen PWA manifesti ve uygulama ikonu
- Uygulama kabuğu için temel çevrimdışı önbellek
- Fotoğraf galerisi üzerinden JPG, PNG ve WEBP seçimi (15 MB sınırı)
- İnsan ve makine/nesne için ayrı üretim modları
- İki moda özel hareket önerileri
- Dikey, yatay ve kare çıktı seçenekleri; 5–60 saniye hedef süre
- Kaynak görsel ve proje ayarlarının önizlemesi

## Önemli: telefon ve video üretimi

Bu sürüm Galaxy A17 üzerinde arayüz ve proje kontrolü için tasarlanmıştır. Büyük görüntüden-video modellerinin doğrudan A17 üzerinde yüksek kalitede çalışacağı varsayılmamaktadır. En iyi kalite için model hesaplaması ileride GPU'lu bir bilgisayarda veya güvenilir bir GPU sunucusunda çalıştırılacaktır. Telefon yalnızca kontrol cihazı olarak kalabilir.

Şu an gerçek video üretimi etkin değildir. Üretim düğmesi yalnızca proje girdilerini doğrular; model çalıştırdığı izlenimi vermez.

## Android'de ana ekrana ekleme

1. Uygulamanın HTTPS üzerinden yayınlanması gerekir.
2. Galaxy A17'de Chrome ile uygulama adresini aç.
3. Chrome menüsünden **Ana ekrana ekle** veya **Uygulamayı yükle** seçeneğini kullan.
4. Uygulama simgesinden tam ekran benzeri görünümde aç.

GitHub'daki kaynak kod klasörü tek başına herkese açık çalışan bir web uygulaması değildir; HTTPS hosting (ör. GitHub Pages) ayrıca yapılandırılmalıdır.

## Kaynak kodu ve backend

- Frontend: HTML, CSS, JavaScript, PWA
- Backend: Python + FastAPI
- Model çalıştırma hedefi: ComfyUI
- İnsan hareketi: Wan-Animate gibi kontrollü I2V/character animation adayları
- Makine/nesne: CAD/3D dosyası varsa gerçek geometriyi animasyon; fotoğraftan 3D yalnızca yaklaşık geometri
- Video işleme: Blender + FFmpeg

Teknik mimari, lisanslar ve donanım gereksinimleri: [VIDEO_ENGINE_PLAN.md](VIDEO_ENGINE_PLAN.md).

## Geliştirme durumu

1. [x] Mobil öncelikli kullanıcı arayüzü
2. [x] İnsan / makine-nesne modu ve örnek hareket komutları
3. [x] PWA manifesti, ikon ve temel uygulama kabuğu önbelleği
4. [ ] HTTPS hosting ve Galaxy A17 gerçek cihaz testi
5. [ ] Güvenli kullanıcı oturumu ve fotoğraf yükleme API'si
6. [ ] GPU video motoru ve doğrulanmış model workflow'u
7. [ ] İş kuyruğu, ilerleme ve MP4 indirme
