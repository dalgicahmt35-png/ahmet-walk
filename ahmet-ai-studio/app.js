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
const modeMeta=document.getElementById('modeMeta');
const outputMeta=document.getElementById('outputMeta');
const promptHint=document.getElementById('promptHint');
let currentImageUrl=null;
let selectedMode='human';
let toastTimer=null;
function notify(message){toast.textContent=message;toast.classList.add('show');clearTimeout(toastTimer);toastTimer=setTimeout(()=>toast.classList.remove('show'),3200)}
function loadImage(file){
 if(!file)return;
 if(!['image/jpeg','image/png','image/webp'].includes(file.type)){notify('Lütfen JPG, PNG veya WEBP fotoğraf seç.');return}
 if(file.size>15*1024*1024){notify('Fotoğraf boyutu 15 MB sınırını aşamaz.');return}
 if(currentImageUrl)URL.revokeObjectURL(currentImageUrl);
 currentImageUrl=URL.createObjectURL(file);
 photoPreview.src=currentImageUrl;photoPreview.hidden=false;uploadContent.hidden=true;removeImage.hidden=false;
 stageImage.src=currentImageUrl;stageImage.hidden=false;stagePlaceholder.hidden=true;
 projectStatus.textContent='Fotoğraf seçildi';
}
photoInput.addEventListener('change',e=>loadImage(e.target.files[0]));
['dragenter','dragover'].forEach(name=>uploadArea.addEventListener(name,e=>{e.preventDefault();uploadArea.classList.add('dragover')}));
['dragleave','drop'].forEach(name=>uploadArea.addEventListener(name,e=>{e.preventDefault();uploadArea.classList.remove('dragover')}));
uploadArea.addEventListener('drop',e=>loadImage(e.dataTransfer.files[0]));
removeImage.addEventListener('click',e=>{e.preventDefault();e.stopPropagation();if(currentImageUrl)URL.revokeObjectURL(currentImageUrl);currentImageUrl=null;photoInput.value='';photoPreview.hidden=true;stageImage.hidden=true;uploadContent.hidden=false;stagePlaceholder.hidden=false;removeImage.hidden=true;projectStatus.textContent='Fotoğraf bekleniyor'});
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
document.getElementById('generateButton').addEventListener('click',()=>{
 if(!currentImageUrl){notify('Önce galerinden bir fotoğraf seç.');document.getElementById('uploadArea').scrollIntoView({behavior:'smooth',block:'center'});return}
 if(!promptInput.value.trim()){notify('Hareket açıklamasını yazmalısın.');promptInput.focus();return}
 projectStatus.textContent='Taslak hazır · Üretim motoru bekleniyor';
 notify('Taslağın hazır. Gerçek video üretimi bu sürümde henüz etkin değil.');
});
