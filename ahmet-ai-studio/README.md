# Ahmet AI Studio

Galaxy A17 öncelikli, fotoğraftan komutla hareketli video üretmek üzere geliştirilen mobil web stüdyosu.

## Mobil arayüz

- Android / Galaxy A17 için mobil öncelikli arayüz ve PWA altyapısı
- Galeriden JPG, PNG, WEBP yükleme (15 MB sınırı)
- İnsan ve makine/nesne için ayrı üretim modları
- Hareket komutu, en-boy oranı ve süre seçimi
- Backend'e fotoğraf gönderme, üretim kuyruğunu izleme, MP4 oynatma ve kaydetme

## Video üretim API'si (0.4 geliştirme sürümü)

FastAPI backend artık:
- Fotoğrafı ComfyUI'ye yükler.
- İnsan veya nesne moduna ait API workflow dosyasını seçer.
- Prompt, görsel, seed, kare sayısı ve çözünürlük yer tutucularını workflow içine yerleştirir.
- ComfyUI üretim kuyruğuna iş gönderir.
- İş durumunu sorgular ve video çıktısını telefona aktarır.

**Önemli:** ComfyUI, uygun model ağırlıkları ve iki gerçek API-format workflow dosyası kurulmadan video üretilemez. Workflow dosyaları model/sürüm/node ID'lerine bağlı olduğundan uydurma örnek JSON eklenmedi. Gerekli kurulum: [backend/workflows/README.md](backend/workflows/README.md).

İlk çalışan uçtan uca test 5 saniyeyle sınırlandırılmıştır. 10/30/60 saniye seçenekleri arayüzde görünse de API şu aşamada yalnızca 5 saniyelik test kabul eder. Uzun video sahneleme ve FFmpeg birleştirme sonraki aşamadır.

## Ücretsiz Google Colab GPU kurulumu

İlk gerçek video denemesi için [Ahmet AI Studio Colab defterini](colab/Ahmet_AI_Studio_Colab.ipynb) Google Colab'de aç. GPU çalışma zamanını seçip hücreleri sırayla çalıştır. Defter ComfyUI'yi, FastAPI backend'i ve Wan 2.2 TI2V 5B model dosyalarını kurar; uygulamayı Colab'ın oturum korumalı port penceresinde açar. İlk model indirmesi yaklaşık 17 GB'tır. Ücretsiz GPU erişimi garanti edilmez ve oturum geçicidir.

İlk sürümde insan ve makine modları aynı genel Wan 2.2 5B image-to-video motorunu kullanır; özel Wan-Animate insan hareket aktarımı ve CAD tabanlı tam geometrik makine animasyonu henüz entegre değildir. Yalnızca 5 saniyelik deneme açıktır.

## Çalıştırma

Backend:
```bash
cd backend
python -m venv .venv
source .venv/bin/activate  # Windows: .venv\\Scripts\\activate
pip install -r requirements.txt
uvicorn main:app --host 127.0.0.1 --port 8000
```

Backend aynı origin üzerinden mobil arayüzü de sunar; API ve PWA tek adreste çalışır. ComfyUI varsayılan olarak `http://127.0.0.1:8188` adresinde beklenir. Ortam ayarları için [backend/.env.example](backend/.env.example) dosyasını kullan.\n\nGalaxy A17'den güvenli HTTPS erişimi için bilgisayar ve telefon aynı özel Tailscale ağına bağlanmalı; Tailscale Serve üzerinden yalnızca backend'in yerel `127.0.0.1:8000` portu tailnet içinde HTTPS ile sunulmalıdır. ComfyUI'nin `8188` portunu internete veya tailnet dışına açma. Bilgisayar açık ve backend/ComfyUI çalışır durumda olmalıdır.

Backend Docker imajı için proje klasöründen `docker build -f backend/Dockerfile -t ahmet-ai-studio .` komutunu kullan. ComfyUI ayrı bir GPU servisi olarak çalışmalıdır; Docker Desktop'ta backend container'ından host makineye erişim için `COMFYUI_URL=http://host.docker.internal:8188` ayarlanmalıdır. Yerel geliştirmede Docker kullanmadan doğrudan Python ile çalıştırmak daha basittir.

## Ücretsiz çalışma ve donanım

- Kaynak kodu ve açık ağırlıklar ücretsiz olabilir; lisans koşulları modele göre değişir.
- GPU hesaplama gücü, elektrik, depolama ve internet kullanımı kaynak gerektirir.
- Galaxy A17 uygulamayı kontrol eder; büyük video modellerinin doğrudan telefonda yüksek kalitede çalışacağı varsayılmaz.
- Ücretsiz bulut GPU kotası sürekli veya garantili değildir.
- Fotoğraflar yalnızca kullanıcının kontrol ettiği güvenilir backend'e gönderilmelidir. ComfyUI portunu internete doğrudan açma.

## Mimari ve modeller

Ayrıntılar: [VIDEO_ENGINE_PLAN.md](VIDEO_ENGINE_PLAN.md).
- İnsan: Wan-Animate gibi referans/karakter animasyon akışları.
- Makine/nesne: mümkünse CAD/3D kaynak + Blender; fotoğraftan 3D yalnızca yaklaşık geometri.
- Sinematik image-to-video adayları: HunyuanVideo 1.5 ve Wan ailesi.
- ComfyUI: model workflow çalışma zamanı.
- FFmpeg: uzun klipleri birleştirme ve MP4 dışa aktarma.

## Geliştirme durumu

1. [x] Galaxy A17 mobil öncelikli arayüz ve PWA kabuğu
2. [x] Fotoğraf yükleme, insan/nesne modları ve hareket komutları
3. [x] FastAPI fotoğraf yükleme ve üretim işi endpoint'i
4. [x] ComfyUI workflow yükleme, kuyruğa gönderme, durum sorgulama ve video indirme altyapısı
5. [x] Backend CI derleme ve birim test akışı
6. [ ] Gerçek insan ve nesne ComfyUI workflow'larının kurulması ve GPU testleri
7. [ ] HTTPS hosting, güvenli oturum ve Galaxy A17 uçtan uca test
8. [ ] 10–60 saniye sahne üretimi, FFmpeg birleştirme ve kalite kontrolü

CI sonucu ve model entegrasyonu tamamlanmadan uygulama "video üretiyor" olarak kabul edilmemelidir.
