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
   const ready=Boolean(data.workflow_configured);
   setConnection(ready,ready?'Üretim motoru hazır':'Motor bağlı · Kurulum eksik');
   engineNotice.textContent=ready?'Üretim motoru yanıt veriyor. Fotoğrafını ve komutunu gönderebilirsin.':'ComfyUI yanıt veriyor ancak gerekli workflow dosyalarından biri eksik.';
  }else{setConnection(false,'Üretim motoru çevrimdışı');engineNotice.textContent='API erişilebilir ancak ComfyUI üretim motoru çalışmıyor.'}
 }catch(error){setConnection(false,'API bağlantısı yok');engineNotice.textContent='Bu mobil arayüzün video üretmesi için API adresi ve ComfyUI motoru kurulmalıdır.'}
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

function buildScenePlan(){
 const request=promptInput.value.trim();
 if(!request){notify('Önce hareket açıklamasını yaz.');promptInput.focus();return}
 const human=selectedMode==='human';
 const guard=human
  ?'Kaynak fotoğraftaki kişinin kimliğini, yüz hatlarını, göz rengini, saç modelini, yaş görünümünü, vücut oranlarını ve kıyafetlerini aynen koru. Tek kişi olarak kalmalı; yüz değiştirme, yeni kişi ekleme veya uzuv çoğaltma yapma. Hareket anatomik, doğal ve yumuşak olsun.'
  :'Kaynak nesnenin/makinenin siluetini, ölçü oranlarını, parça sayısını, bağlantı noktalarını, deliklerini, diş sayılarını, malzemesini ve renklerini aynen koru. Yalnızca tarif edilen parçayı hareket ettir; sabit parçalar sabit kalsın. Yeni parça üretme, geometriyi eğip bükme veya parçaları birleştirme.';
 const camera='Kamera hareketi kontrollü ve yavaş olsun; kadraj, perspektif ve ışık sürekliliğini koru. Tek kesintisiz çekim, doğal hareket bulanıklığı, titreşimsiz görüntü.';
 const prompt= 'KAYNAK GÖRSELİ REFERANS AL. '+guard+' İSTENEN HAREKET: '+request+' '+camera+' 5 saniye boyunca tek ve tutarlı sahne üret. Başlangıç karesindeki görünümle bitiş karesi arasında karakter/nesne tutarlılığını koru.';
 const negative=human
  ?'Yüz değişimi, kimlik kayması, farklı kişi, yüz erimesi, göz veya diş bozulması, ekstra parmak, ekstra kol/bacak, deforme anatomi, kıyafet değişimi, titreme, kare atlama, ani kamera sıçraması, yazı, logo, filigran.'
  :'Geometri bozulması, şekil değişimi, eriyen metal, eğilen gövde, eksik veya fazla parça, değişen diş sayısı, kayan bağlantılar, yanlış dönme ekseni, parçaların iç içe geçmesi, titreşim, perspektif sıçraması, yazı, logo, filigran.';
 document.getElementById('scenePrompt').textContent=prompt;
 document.getElementById('negativePrompt').textContent=negative;
 const beats=human
  ?['0–1 sn: Kaynak fotoğraftaki duruş ve yüz sabitlenir.','1–4 sn: Yalnızca tarif edilen doğal hareket gerçekleşir.','4–5 sn: Hareket yumuşakça tamamlanır; yüz ve kıyafetler korunur.']
  :['0–1 sn: Makinenin tüm parçaları ve başlangıç konumu sabitlenir.','1–4 sn: Yalnızca tarif edilen parça/eksen hareket eder; diğer parçalar sabit kalır.','4–5 sn: Hareket kontrollü biçimde tamamlanır; geometri ve bağlantılar korunur.'];
 document.getElementById('sceneBeats').innerHTML=beats.map(x=>'<li>'+x+'</li>').join('');
 document.getElementById('directorResults').hidden=false;
 document.getElementById('directorResults').scrollIntoView({behavior:'smooth',block:'nearest'});
 projectStatus.textContent='Sahne planı hazır';
}
document.getElementById('planSceneButton').addEventListener('click',buildScenePlan);
document.getElementById('directorResults').addEventListener('click',async e=>{
 const button=e.target.closest('[data-copy]');if(!button)return;
 const value=document.getElementById(button.dataset.copy).textContent;
 try{await navigator.clipboard.writeText(value);notify('Metin kopyalandı.')}
 catch{const area=document.createElement('textarea');area.value=value;document.body.appendChild(area);area.select();document.execCommand('copy');area.remove();notify('Metin kopyalandı.')}
});


const localGenerateButton=document.getElementById('localGenerateButton');
const motionStyle=document.getElementById('motionStyle');
const localProgress=document.getElementById('localProgress');
const localProgressBar=document.getElementById('localProgressBar');
const localProgressText=document.getElementById('localProgressText');
function loadBitmap(file){
 if('createImageBitmap' in window)return createImageBitmap(file);
 return new Promise((resolve,reject)=>{const img=new Image();const url=URL.createObjectURL(file);img.onload=()=>{URL.revokeObjectURL(url);resolve(img)};img.onerror=reject;img.src=url});
}
function drawCover(ctx,img,w,h,scale,shiftX,shiftY){
 const base=Math.max(w/img.width,h/img.height),drawW=img.width*base*scale,drawH=img.height*base*scale;
 ctx.fillStyle='#080a10';ctx.fillRect(0,0,w,h);ctx.drawImage(img,(w-drawW)/2+shiftX,(h-drawH)/2+shiftY,drawW,drawH);
}
async function createLocalVideo(){
 if(!selectedFile){notify('Önce galerinden bir fotoğraf seç.');return}
 if(!window.MediaRecorder||!HTMLCanvasElement.prototype.captureStream){notify('Bu tarayıcı video kaydını desteklemiyor. Chrome ile tekrar dene.');return}
 localGenerateButton.disabled=true;generateButton.disabled=true;localProgress.hidden=false;localProgressBar.style.width='0%';localProgressText.textContent='Fotoğraf hazırlanıyor…';
 let bitmap,stream;
 try{
  bitmap=await loadBitmap(selectedFile);
  const shape=ratio.value,w=shape==='16:9'?1280:720,h=shape==='1:1'?720:shape==='16:9'?720:1280;
  const canvas=document.createElement('canvas');canvas.width=w;canvas.height=h;const ctx=canvas.getContext('2d',{alpha:false});
  const fps=30,totalFrames=150;stream=canvas.captureStream(fps);
  const mime=['video/webm;codecs=vp9','video/webm;codecs=vp8','video/webm'].find(type=>MediaRecorder.isTypeSupported(type));
  if(!mime)throw new Error('Bu cihazda desteklenen WebM biçimi bulunamadı.');
  const recorder=new MediaRecorder(stream,{mimeType:mime,videoBitsPerSecond:5000000}),chunks=[];
  recorder.ondataavailable=e=>{if(e.data&&e.data.size)chunks.push(e.data)};
  const stopped=new Promise((resolve,reject)=>{recorder.onstop=resolve;recorder.onerror=()=>reject(new Error('Video kaydı sırasında hata oluştu.'))});
  recorder.start(200);
  for(let frame=0;frame<totalFrames;frame++){
   const t=frame/(totalFrames-1),ease=t*t*(3-2*t);let scale=1,dx=0,dy=0;
   if(motionStyle.value==='zoom')scale=1+0.20*ease;
   else if(motionStyle.value==='zoomout')scale=1.20-0.20*ease;
   else if(motionStyle.value==='pan'){scale=1.22;dx=(0.5-t)*w*0.16}
   else{scale=1+0.16*ease;dx=(0.5-t)*w*0.07;dy=(t-0.5)*h*0.025}
   drawCover(ctx,bitmap,w,h,scale,dx,dy);
   if(frame%5===0){localProgressBar.style.width=Math.round((frame+1)/totalFrames*100)+'%';localProgressText.textContent='Video oluşturuluyor… %'+Math.round((frame+1)/totalFrames*100)}
   await new Promise(resolve=>setTimeout(resolve,1000/fps));
  }
  recorder.stop();await stopped;const blob=new Blob(chunks,{type:'video/webm'});if(!blob.size)throw new Error('Video dosyası boş oluştu. Tekrar dene.');
  if(activeVideoUrl)URL.revokeObjectURL(activeVideoUrl);activeVideoUrl=URL.createObjectURL(blob);
  generatedVideo.src=activeVideoUrl;generatedVideo.hidden=false;stageImage.hidden=true;stagePlaceholder.hidden=true;
  downloadVideo.href=activeVideoUrl;downloadVideo.download='ahmet-ai-studio-video.webm';downloadVideo.hidden=false;
  projectStatus.textContent='Telefonunda video hazır';localProgressBar.style.width='100%';localProgressText.textContent='Tamamlandı · '+(blob.size/1024/1024).toFixed(1)+' MB';notify('Hareketli videon hazır. İzleyebilir veya indirebilirsin.');
 }catch(error){notify(error.message||'Video oluşturulamadı.')}
 finally{if(bitmap&&bitmap.close)bitmap.close();if(stream)stream.getTracks().forEach(track=>track.stop());localGenerateButton.disabled=false;generateButton.disabled=false}
}
localGenerateButton.addEventListener('click',createLocalVideo);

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
  projectStatus.textContent='Üretim başlatılamadı';
  notify(error.message||'Beklenmeyen bir hata oluştu.');
 }finally{
  generateButton.disabled=false;generateButton.innerHTML=originalLabel;
 }
});
checkEngine();
