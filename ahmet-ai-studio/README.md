# Ahmet AI Studio

Fotoğrafları hareketli videolara dönüştürmek için tasarlanan, telefon ve bilgisayarda çalışan web tabanlı stüdyo.

## Mevcut sürüm: 0.1.0

- Responsive Türkçe arayüz
- JPG, PNG ve WEBP fotoğraf seçme / sürükleyip bırakma
- Yüklenen fotoğrafın önizlemesi
- Hareket açıklaması alanı ve karakter sayacı
- 5, 10, 30 ve 60 saniyelik hedef süre seçenekleri
- Dikey, yatay ve kare görüntü oranı seçimi
- Proje taslağı doğrulaması

> Bu sürüm arayüz prototipidir. Henüz gerçek yapay zekâ video üretimi yapmaz; üretim düğmesi yalnızca proje girdilerini doğrular. Gerçek video motoru ve sunucu entegrasyonu sonraki aşamadır.

## Çalıştırma

`index.html` dosyasını güncel bir tarayıcıda açman yeterlidir. Geliştirme sırasında VS Code Live Server kullanabilirsin.

## Yol haritası

1. [x] İlk responsive arayüz
2. [x] Fotoğraf yükleme ve önizleme
3. [x] Prompt ve video ayarları
4. [ ] FastAPI servis katmanı
5. [ ] ComfyUI / açık kaynak video modeli bağlantısı
6. [ ] İş kuyruğu, ilerleme takibi ve hata yönetimi
7. [ ] FFmpeg ile sahneleri birleştirme ve MP4 çıktısı
8. [ ] Kullanıcı projeleri ve güvenli dosya saklama

## Teknik hedef

- Frontend: HTML, CSS, JavaScript
- Backend: Python + FastAPI
- Video üretimi: ComfyUI üzerinden uygun açık kaynak video modeli
- İşleme: FFmpeg
- Çıktı: MP4

Uzun video üretimi GPU belleği ve işlem süresi gerektirir. Açık kaynak yazılım kullanmak, GPU altyapısının ücretsiz veya sınırsız olacağı anlamına gelmez.
