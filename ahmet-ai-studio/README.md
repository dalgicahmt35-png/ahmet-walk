# Ahmet AI Studio

Galaxy A17 öncelikli, fotoğraftan komutla kısa video üretmek üzere geliştirilen mobil web stüdyosu.

## Neler hazır?

- Android için mobil PWA arayüzü; fotoğraf yükleme, insan/nesne modu, hareket komutu, MP4 önizleme ve kaydetme.
- FastAPI backend ve ComfyUI bağlantısı.
- Wan 2.2 TI2V 5B için iki ComfyUI API-format workflow dosyası.
- Fotoğraf yükleme, iş kuyruğu, durum sorgulama ve video indirme uçları.
- CI içinde Python/JavaScript, JSON, workflow ve Docker kontrolleri.

## İlk video denemesi — Google Colab

[**Ahmet AI Studio'yu Google Colab'de aç**](https://colab.research.google.com/github/dalgicahmt35-png/ahmet-walk/blob/ahmet-ai-studio/ahmet-ai-studio/colab/Ahmet_AI_Studio_Colab.ipynb)

1. Colab'de **Runtime → Change runtime type → GPU** seç.
2. Defterdeki hücreleri sırayla çalıştır.
3. Wan 2.2 model dosyalarının indirilmesini bekle (yaklaşık 17 GB).
4. Son hücrede açılan uygulama penceresini kullan.
5. Fotoğraf yükle, hareket komutunu yaz ve 5 saniyelik deneme videosunu üret.

Ücretsiz Colab GPU erişimi garanti edilmez; kullanılabilir GPU, oturum süresi ve kota değişebilir. GPU yoksa üretim yapılamaz. Oturum geçicidir; oturum kapanınca servisler durur ve defter yeniden çalıştırılmalıdır.

## Model ve kalite sınırları

İlk çalışan motor, hem insan hem makine/nesne modunda genel Wan 2.2 TI2V 5B image-to-video modelini kullanır. İki modun workflow'ları ayrı dosyadır ve negatif promptları farklıdır; ancak insan modu henüz özel Wan-Animate hareket aktarımı değildir. Tek fotoğraftan üretilen makine videosu da CAD doğruluğu veya gerçek ölçü garantisi vermez. Tam mekanik doğruluk için STEP/STL/GLB gibi gerçek 3D kaynak ve Blender animasyonu gerekir.

İlk API denemesi 5 saniyeyle sınırlıdır. 10–60 saniyelik çok sahneli üretim ve FFmpeg birleştirme henüz etkin değildir.

## Yerel çalıştırma

Backend:
```bash
cd backend
python -m venv .venv
source .venv/bin/activate  # Windows: .venv\\Scripts\\activate
pip install -r requirements.txt
uvicorn main:app --host 127.0.0.1 --port 8000
```

ComfyUI varsayılan olarak `http://127.0.0.1:8188` adresinde beklenir. Model dosyaları ve dizinleri için [workflow kurulum kılavuzuna](backend/workflows/README.md) bak.

## Geliştirme durumu

1. [x] Mobil PWA arayüzü ve fotoğraf yükleme
2. [x] FastAPI üretim API'si ve ComfyUI istemcisi
3. [x] Wan 2.2 5B insan/nesne API workflow dosyaları
4. [x] Google Colab GPU kurulum defteri
5. [x] CI'da workflow/notebook JSON doğrulaması
6. [ ] Colab GPU üzerinde gerçek uçtan uca video üretiminin kullanıcı oturumunda doğrulanması
7. [ ] Özel Wan-Animate insan hareket aktarımı
8. [ ] CAD/Blender tabanlı geometrisi korunan mekanik animasyon
9. [ ] 10–60 saniyelik sahne birleştirme, HTTPS barındırma ve Galaxy A17 son testi

Kod ve açık model ağırlıkları ücretsiz olabilir; GPU hesaplama kaynağı garanti edilmez. Fotoğrafları yalnızca güvendiğin çalışma ortamlarına yükle.
