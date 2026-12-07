const photoInput=document.getElementById('photoInput');
const uploadArea=document.getElementById('uploadArea');
const uploadContent=document.getElementById('uploadContent');
const photoPreview=document.getElementById('photoPreview');
const stageImage=document.getElementById('stageImage');
const stagePlaceholder=document.getElementById('stagePlaceholder');
const generatedVideo=document.getElementById('generatedVideo');
const downloadVideo=document.getElementById('downloadVideo');
const removeImage=document.getElementById('removeImage');
const promptInput=document.getElementById('prompt');
const charCount=document.getElementById('charCount');
const duration=document.getElementById('duration');
const ratio=document.getElementById('ratio');
const projectStatus=document.getElementById('projectStatus');
const toast=document.getElementById('toast');
const modeMeta=document.getElementById('modeMeta');
const outputMeta=document.getElementById('outputMeta');
const promptHint=document.getElementById('promptHint');
const generateButton=document.getElementById('generateButton');
const engineNotice=document.getElementById('engineNotice');
const connectionLabel=document.getElementById('connectionLabel');
const connectionDot=document.getElementById('connectionDot');
const API_BASE=(window.AHMET_API_BASE||'').replace(/\/$/,'');
let currentImageUrl=null;
let selectedFile=null;
let selectedMode='human';
let toastTimer=null;
let activeVideoUrl=null;
function apiUrl(path){return API_BASE+path}
function notify(message){toast.textContent=message;toast.classList.add('show');clearTimeout(toastTimer);toastTimer=setTimeout(()=>toast.classList.remove('show'),4200)}
function setConnection(online,label){connectionLabel.textContent=label;connectionDot.style.background=online?'#72d6a0':'#d69b72'}
async function checkEngine(){
 try{
  const response=await fetch(apiUrl('/api/engine/status'),{cache:'no-store'});
  if(!response.ok)throw new Error('API yanıt vermedi');
  const data=await response.json();
  if(data.available){
   const ready=Boolean(data.gpu_ready);
   setConnection(ready,ready?'GPU ve üretim motoru hazır':(data.gpu_available?'GPU bağlı · Workflow eksik':'GPU algılanmadı'));
   engineNotice.textContent=ready?'GPU destekli üretim motoru hazır. Fotoğrafını ve komutunu gönderebilirsin.':(data.gpu_available?'GPU algılandı ancak gerekli workflow dosyalarından biri eksik.':'ComfyUI yanıt veriyor ancak GPU algılanmadı. Gerçek video üretimi için NVIDIA/CUDA destekli GPU sunucusu bağlanmalı.');
  }else{setConnection(false,'Üretim motoru çevrimdışı');engineNotice.textContent='API erişilebilir ancak ComfyUI üretim motoru çalışmıyor.'}
 }catch(error){setConnection(false,'API bağlantısı yok');engineNotice.textContent='Gerçek fotoğraf animasyonu için GPU sunucusu gerekiyor. Uygulama AI motoruna bağlandığında fotoğrafını ve hareket tarifini gönderecek.'}
}
function loadImage(file){
 if(!file)return;
 if(!['image/jpeg','image/png','image/webp'].includes(file.type)){notify('Lütfen JPG, PNG veya WEBP fotoğraf seç.');return}
 if(file.size>15*1024*1024){notify('Fotoğraf boyutu 15 MB sınırını aşamaz.');return}
 if(currentImageUrl)URL.revokeObjectURL(currentImageUrl);
 selectedFile=file;
 currentImageUrl=URL.createObjectURL(file);
 photoPreview.src=currentImageUrl;photoPreview.hidden=false;uploadContent.hidden=true;removeImage.hidden=false;
 stageImage.src=currentImageUrl;stageImage.hidden=false;stagePlaceholder.hidden=true;
 generatedVideo.hidden=true;downloadVideo.hidden=true;
 projectStatus.textContent='Fotoğraf seçildi';
}
photoInput.addEventListener('change',e=>loadImage(e.target.files[0]));
['dragenter','dragover'].forEach(name=>uploadArea.addEventListener(name,e=>{e.preventDefault();uploadArea.classList.add('dragover')}));
['dragleave','drop'].forEach(name=>uploadArea.addEventListener(name,e=>{e.preventDefault();uploadArea.classList.remove('dragover')}));
uploadArea.addEventListener('drop',e=>loadImage(e.dataTransfer.files[0]));
removeImage.addEventListener('click',e=>{
 e.preventDefault();e.stopPropagation();
 if(currentImageUrl)URL.revokeObjectURL(currentImageUrl);
 if(activeVideoUrl)URL.revokeObjectURL(activeVideoUrl);
 currentImageUrl=null;selectedFile=null;photoInput.value='';
 photoPreview.hidden=true;stageImage.hidden=true;generatedVideo.hidden=true;downloadVideo.hidden=true;
 uploadContent.hidden=false;stagePlaceholder.hidden=false;removeImage.hidden=true;projectStatus.textContent='Fotoğraf bekleniyor';
});
promptInput.addEventListener('input',()=>charCount.textContent=promptInput.value.length+' / 1000');
document.querySelectorAll('.mode-card').forEach(button=>button.addEventListener('click',()=>{
 selectedMode=button.dataset.mode;
 document.querySelectorAll('.mode-card').forEach(item=>{const active=item===button;item.classList.toggle('selected',active);item.setAttribute('aria-pressed',String(active))});
 const human=selectedMode==='human';
 modeMeta.textContent=human?'İnsan':'Makine / Nesne';
 promptHint.textContent=human?'Yüz, saç ve kıyafetlerin korunmasını belirt.':'Şekil, ölçü, parça konumu ve malzemenin korunmasını belirt.';
 promptInput.placeholder=human?'Örnek: Kişi doğal biçimde yürüsün. Yüzü, saçları ve kıyafetleri fotoğraftakiyle aynı kalsın...':'Örnek: Makine gövdesi aynı kalsın. Yalnızca mil kendi ekseninde dönsün; dişlilerin geometrisi bozulmasın...';
 document.getElementById('quickPrompts').innerHTML=human
 ?'<button type="button" data-prompt="Kişi doğal bir şekilde kameraya doğru yürüsün. Yüzü, saçları ve kıyafetleri değişmesin.">Yürüme</button><button type="button" data-prompt="Kişi hafifçe gülümsesin ve başını doğal biçimde çevirsin. Yüz kimliği aynı kalsın.">Gülümseme</button><button type="button" data-prompt="Kamera yavaşça yaklaşsın. Kişinin yüzü ve vücut oranları bozulmasın.">Kamera yaklaşsın</button>'
 :'<button type="button" data-prompt="Makine gövdesi sabit kalsın; yalnızca mil kendi ekseninde dönsün. Parça geometrileri değişmesin.">Mil dönsün</button><button type="button" data-prompt="Dişli çarklar birbirine uygun yönde dönsün. Diş sayısı ve geometrisi aynı kalsın.">Dişli hareketi</button><button type="button" data-prompt="Kamera nesnenin etrafında yavaşça dönsün. Nesnenin şekli ve oranları değişmesin.">3D kamera dönüşü</button>';
}));
document.getElementById('quickPrompts').addEventListener('click',e=>{const button=e.target.closest('[data-prompt]');if(!button)return;promptInput.value=button.dataset.prompt;charCount.textContent=promptInput.value.length+' / 1000'});


function updateOutput(){outputMeta.textContent=duration.value+' saniye · '+ratio.value}
duration.addEventListener('change',updateOutput);ratio.addEventListener('change',updateOutput);
const sleep=ms=>new Promise(resolve=>setTimeout(resolve,ms));
async function readError(response){
 let body={};try{body=await response.json()}catch{}
 return body.detail||body.message||('Sunucu hatası: '+response.status);
}
async function watchJob(jobId){
 for(let attempt=0;attempt<1200;attempt++){
  await sleep(3000);
  const response=await fetch(apiUrl('/api/jobs/'+encodeURIComponent(jobId)),{cache:'no-store'});
  if(!response.ok)throw new Error(await readError(response));
  const job=await response.json();
  if(job.status==='completed'){
   const videoPath=apiUrl(job.video_url);
   generatedVideo.src=videoPath;generatedVideo.hidden=false;stageImage.hidden=true;stagePlaceholder.hidden=true;
   downloadVideo.href=videoPath;downloadVideo.hidden=false;
   projectStatus.textContent='Video hazır';
   return;
  }
  if(job.status==='failed')throw new Error(job.message||'Video motoru üretimi tamamlayamadı.');
  projectStatus.textContent=job.status==='queued'?'Üretim kuyruğunda':'Video üretiliyor';
  generateButton.innerHTML='<span>◌</span> Video hazırlanıyor…';
 }
 throw new Error('Üretim uzun sürdü. İş sunucuda devam ediyor olabilir; durumunu daha sonra kontrol et.');
}
generateButton.addEventListener('click',async()=>{
 if(!selectedFile){notify('Önce galerinden bir fotoğraf seç.');document.getElementById('uploadArea').scrollIntoView({behavior:'smooth',block:'center'});return}
 if(!promptInput.value.trim()){notify('Hareket açıklamasını yazmalısın.');promptInput.focus();return}
 if(Number(duration.value)!==5){notify('İlk çalışan üretim testi 5 saniye. Uzun sahneleri sonraki aşamada birleştireceğiz.');return}
 const originalLabel='<span>✦</span> 5 saniyelik videoyu üret <b>→</b>';
 generateButton.disabled=true;generateButton.textContent='Fotoğraf gönderiliyor…';projectStatus.textContent='Sunucu bağlantısı kontrol ediliyor';
 try{
  const form=new FormData();
  form.append('image',selectedFile,selectedFile.name);
  form.append('prompt',promptInput.value.trim());
  form.append('negative_prompt',selectedMode==='human'?'face identity change, face distortion, extra limbs, extra fingers, bad anatomy, clothing change, flicker, jitter, duplicate person, text, watermark':'geometry deformation, warped rigid parts, changing dimensions, extra or missing components, incorrect rotation axis, intersecting parts, flicker, jitter, text, watermark');
  form.append('mode',selectedMode);
  form.append('duration_seconds',duration.value);
  form.append('aspect_ratio',ratio.value);
  const response=await fetch(apiUrl('/api/jobs'),{method:'POST',body:form});
  if(!response.ok)throw new Error(await readError(response));
  const job=await response.json();
  projectStatus.textContent='Üretim kuyruğunda';
  notify('Üretim işi kuyruğa eklendi.');
  await watchJob(job.job_id);
  notify('Videon hazır. İzleyebilir veya telefonuna kaydedebilirsin.');
 }catch(error){
  projectStatus.textContent='AI motoruna ulaşılamadı';
  notify(error.message||'Beklenmeyen bir hata oluştu.');
 }finally{
  generateButton.disabled=false;generateButton.innerHTML=originalLabel;
 }
});
checkEngine();
