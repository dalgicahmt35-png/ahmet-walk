# Ahmet AI Studio

Fotoğrafları hareketli videolara dönüştürmek için tasarlanan, telefon ve bilgisayarda çalışan web tabanlı stüdyo.

## Mevcut sürüm: 0.2.0 (prototip)

- Responsive Türkçe arayüz ve fotoğraf önizlemesi
- Hareket açıklaması, süre ve görüntü oranı ayarları
- FastAPI başlangıç servisi
- Model profili endpoint'i ve ComfyUI durum kontrolü
- HunyuanVideo 1.5 I2V kalite odaklı aday, Wan 2.2 alternatif
- Video üretimi henüz etkin değil; doğrulanmış ComfyUI API workflow ve GPU motoru gerekiyor

## Çalıştırma

Arayüz: `index.html` dosyasını güncel tarayıcıda aç.

Backend:
```bash
cd backend
python -m venv .venv
source .venv/bin/activate  # Windows: .venv\\Scripts\\activate
pip install -r requirements.txt
uvicorn main:app --reload
```

Motor ayarları için `backend/.env.example` dosyasına bak. ComfyUI varsayılan olarak `http://127.0.0.1:8188` adresinde beklenir.

## Video motoru

Ayrıntılı ücretsiz/açık model stratejisi ve donanım sınırlamaları: [VIDEO_ENGINE_PLAN.md](VIDEO_ENGINE_PLAN.md).

Önemli: Model ağırlıklarının ücretsiz indirilmesi, GPU hesaplamasının ücretsiz veya sınırsız olduğu anlamına gelmez. HunyuanVideo 1.5 lisans koşulları kullanımdan önce incelenmelidir. Telefon uygulaması arayüz görevi görecek; model üretimi GPU'lu bir bilgisayarda veya izin verilen bir bulut GPU ortamında çalışacaktır.

## Yol haritası

1. [x] Responsive ön yüz ve fotoğraf önizlemesi
2. [x] FastAPI başlangıç servisi
3. [x] ComfyUI bağlantı durum kontrolü
4. [ ] GPU ortamında HunyuanVideo 1.5 I2V kurulumu ve kısa test
5. [ ] Doğrulanmış ComfyUI API workflow'unun entegrasyonu
6. [ ] Güvenli fotoğraf yükleme, iş kuyruğu ve ilerleme takibi
7. [ ] FFmpeg ile kısa sahneleri birleştirme, kare enterpolasyonu ve MP4 dışa aktarma
8. [ ] Kullanıcı projeleri ve güvenli dosya saklama
