const photoInput=document.getElementById('photoInput');
const uploadArea=document.getElementById('uploadArea');
const uploadContent=document.getElementById('uploadContent');
const photoPreview=document.getElementById('photoPreview');
const stageImage=document.getElementById('stageImage');
const stagePlaceholder=document.getElementById('stagePlaceholder');
const removeImage=document.getElementById('removeImage');
const promptInput=document.getElementById('prompt');
const charCount=document.getElementById('charCount');
const duration=document.getElementById('duration');
const ratio=document.getElementById('ratio');
const projectStatus=document.getElementById('projectStatus');
const toast=document.getElementById('toast');
let currentImageUrl=null;
let toastTimer=null;
function notify(message){toast.textContent=message;toast.classList.add('show');clearTimeout(toastTimer);toastTimer=setTimeout(()=>toast.classList.remove('show'),3200)}
function loadImage(file){
  if(!file)return;
  if(!['image/jpeg','image/png','image/webp'].includes(file.type)){notify('Lütfen JPG, PNG veya WEBP formatında fotoğraf seç.');return}
  if(file.size>15*1024*1024){notify('Fotoğraf boyutu 15 MB sınırını aşamaz.');return}
  if(currentImageUrl)URL.revokeObjectURL(currentImageUrl);
  currentImageUrl=URL.createObjectURL(file);
  photoPreview.src=currentImageUrl;photoPreview.hidden=false;uploadContent.hidden=true;removeImage.hidden=false;
  stageImage.src=currentImageUrl;stageImage.hidden=false;stagePlaceholder.hidden=true;
  projectStatus.textContent='Fotoğraf yüklendi';
}
photoInput.addEventListener('change',e=>loadImage(e.target.files[0]));
['dragenter','dragover'].forEach(name=>uploadArea.addEventListener(name,e=>{e.preventDefault();uploadArea.classList.add('dragover')}));
['dragleave','drop'].forEach(name=>uploadArea.addEventListener(name,e=>{e.preventDefault();uploadArea.classList.remove('dragover')}));
uploadArea.addEventListener('drop',e=>loadImage(e.dataTransfer.files[0]));
removeImage.addEventListener('click',e=>{e.preventDefault();e.stopPropagation();if(currentImageUrl)URL.revokeObjectURL(currentImageUrl);currentImageUrl=null;photoInput.value='';photoPreview.hidden=true;stageImage.hidden=true;uploadContent.hidden=false;stagePlaceholder.hidden=false;removeImage.hidden=true;projectStatus.textContent='Fotoğraf bekleniyor'});
promptInput.addEventListener('input',()=>charCount.textContent=promptInput.value.length+' / 700');
duration.addEventListener('change',()=>{document.getElementById('durationMeta').textContent=duration.value+' saniye'});
ratio.addEventListener('change',()=>{const labels={'9:16':'Dikey','16:9':'Yatay','1:1':'Kare'};document.getElementById('ratioMeta').textContent=ratio.value+' · '+labels[ratio.value];document.getElementById('previewStage').style.aspectRatio=ratio.value.replace(':',' / ')});
document.getElementById('generateButton').addEventListener('click',()=>{
  if(!currentImageUrl){notify('Önce bir fotoğraf yüklemelisin.');return}
  if(!promptInput.value.trim()){notify('Fotoğrafın nasıl hareket edeceğini yazmalısın.');promptInput.focus();return}
  projectStatus.textContent='Taslak hazır · Motor bekleniyor';
  notify('Proje bilgileri hazır! Gerçek video üretimi için yapay zekâ motoru henüz bağlanmadı.');
});
