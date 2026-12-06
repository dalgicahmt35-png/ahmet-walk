package com.ahmet.walk

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.content.Intent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class ScheduledDiabetesActivity : Activity() {
    private val meals=listOf("Sabah","Öğle","Akşam","Gece")
    private val steps=listOf("fasting","postmeal","insulin")
    private val answers=linkedMapOf<String,MutableMap<String,Double>>()
    private val handler=Handler(Looper.getMainLooper())
    private var tts:TextToSpeech?=null
    private var recognizer:SpeechRecognizer?=null
    private var ttsReady=false
    private var running=false
    private var step=0
    private lateinit var status:TextView
    private lateinit var summary:TextView
    private lateinit var startButton:Button
    private lateinit var saveButton:Button

    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
        val root=LinearLayout(this).apply{orientation=1;setPadding(dp(20),dp(22),dp(20),dp(24));setBackgroundColor(Color.rgb(241,246,243))}
        root.addView(TextView(this).apply{text="ASİSTAN DOKTOR";textSize=23f;setTextColor(Color.rgb(22,105,65));setTypeface(null,android.graphics.Typeface.BOLD)})
        status=TextView(this).apply{text="Mikrofon düğmesine bastığında sabah, öğle, akşam ve gece için sırayla açlık şekeri, tokluk şekeri ve insülin miktarını soracağım. Tüm cevaplar bitince birlikte kaydedeceğiz.";textSize=16f;setTextColor(Color.DKGRAY);setPadding(0,dp(18),0,dp(18))}
        root.addView(status)
        startButton=Button(this).apply{text="🎙 GÜNLÜK SESLİ KAYDI BAŞLAT";isAllCaps=false;setOnClickListener{begin()}}
        root.addView(startButton,LinearLayout.LayoutParams(-1,dp(56)))
        summary=TextView(this).apply{textSize=14f;setTextColor(Color.rgb(35,65,45));setPadding(0,dp(14),0,dp(12))}
        root.addView(summary)
        saveButton=Button(this).apply{text="Doğru, hepsini kaydet";isAllCaps=false;visibility=android.view.View.GONE;setOnClickListener{saveAll()}}
        root.addView(saveButton,LinearLayout.LayoutParams(-1,dp(52)))
        root.addView(Button(this).apply{text="Elle kayıt ekranını aç";isAllCaps=false;setOnClickListener{startActivity(Intent(this@ScheduledDiabetesActivity,DiabetesTrackerActivity::class.java))}})
        root.addView(Button(this).apply{text="Ana sayfaya dön";isAllCaps=false;setOnClickListener{finish()}})
        setContentView(ScrollView(this).apply{addView(root)})
        meals.forEach{answers[it]=mutableMapOf()}
        tts=TextToSpeech(this){result->
            ttsReady=result==TextToSpeech.SUCCESS
            if(ttsReady){tts?.language=Locale("tr","TR");tts?.setOnUtteranceProgressListener(object:UtteranceProgressListener(){
                override fun onStart(utteranceId:String?){}
                override fun onDone(utteranceId:String?){if(utteranceId=="question")handler.post{listen()}}
                override fun onError(utteranceId:String?){if(utteranceId=="question")handler.post{listen()}}
            })}
        }
        renderSummary()
    }

    private fun begin(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),71);return}
        if(!SpeechRecognizer.isRecognitionAvailable(this)){status.text="Bu telefonda konuşma tanıma hizmeti bulunamadı.";return}
        meals.forEach{answers[it]=mutableMapOf()}
        step=0;running=true;startButton.isEnabled=false;saveButton.visibility=android.view.View.GONE
        try{
            recognizer?.destroy();recognizer=SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(object:RecognitionListener{
                override fun onReadyForSpeech(params:Bundle?){status.text="Dinliyorum..."}
                override fun onBeginningOfSpeech(){}
                override fun onRmsChanged(rmsdB:Float){}
                override fun onBufferReceived(buffer:ByteArray?){}
                override fun onEndOfSpeech(){status.text="Yanıtın değerlendiriliyor..."}
                override fun onError(error:Int){if(running)retry("Seni duyamadım. Bir kez daha söyler misin?")}
                override fun onResults(results:Bundle?){accept(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())}
                override fun onPartialResults(partialResults:Bundle?){}
                override fun onEvent(eventType:Int,params:Bundle?){}
            })
            ask()
        }catch(e:Exception){running=false;startButton.isEnabled=true;status.text="Sesli kayıt başlatılamadı: "+(e.message?: "Bilinmeyen hata")}
    }

    private fun currentMeal()=meals[step/steps.size]
    private fun currentStep()=steps[step%steps.size]
    private fun ask(){
        if(!running)return
        if(step>=meals.size*steps.size){finishQuestions();return}
        val meal=currentMeal()
        val question=when(currentStep()){
            "fasting"->meal+" açlık kan şekeri kaç çıktı? Ölçmediysen ölçmedim diyebilirsin."
            "postmeal"->meal+" tokluk, yani yemek sonrası kan şekeri kaç çıktı? Ölçmediysen ölçmedim diyebilirsin."
            else->meal+" kaç ünite insülin yaptın? Yapmadıysan yapmadım, hatırlamıyorsan bilmiyorum diyebilirsin."
        }
        status.text=meal+" • "+when(currentStep()){"fasting"->"Açlık ölçümü";"postmeal"->"Tokluk ölçümü";else->"İğne miktarı"}+"\n\n"+question+"\n\nAdım "+(step+1)+" / 12"
        if(ttsReady)tts?.speak(question,TextToSpeech.QUEUE_FLUSH,null,"question") else handler.postDelayed({listen()},600)
    }
    private fun listen(){
        if(!running)return
        val intent=Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE,"tr-TR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,3)
        }
        try{recognizer?.startListening(intent)}catch(_:Exception){retry("Mikrofon açılamadı. Tekrar deneyelim.")}
    }
    private fun accept(raw:String){
        if(!running)return
        val answer=raw.trim().lowercase(Locale("tr","TR"))
        if(answer.isBlank()){retry("Yanıt alamadım. Tekrar söyler misin?");return}
        val meal=currentMeal()
        when(currentStep()){
            "fasting","postmeal"->{
                if(answer.contains("ölçmedim")||answer.contains("olcmedim")||answer=="geç"||answer=="gec") Unit
                else{
                    val value=number(answer)
                    if(value==null||value !in 20.0..800.0){retry("Kan şekeri değerini sayı olarak söyle. Ölçmediysen ölçmedim de.");return}
                    answers.getValue(meal)[currentStep()]=value
                }
            }
            "insulin"->when{
                answer.contains("yapmadım")||answer.contains("yapmadim")||answer.contains("vurmadım")||answer.contains("vurmadim")->answers.getValue(meal)["insulin"]=0.0
                answer.contains("bilmiyorum")||answer.contains("hatırlamıyorum")||answer.contains("hatirlamiyorum")||answer=="geç"||answer=="gec"->Unit
                else->{val value=number(answer);if(value==null||value !in 0.0..300.0){retry("İnsülin miktarını ünite olarak söyle. Yapmadıysan yapmadım de.");return};answers.getValue(meal)["insulin"]=value}
            }
        }
        step++;renderSummary();ask()
    }
    private fun number(text:String)=Regex("\\d+(?:[.,]\\d+)?").find(text)?.value?.replace(',','.')?.toDoubleOrNull()
    private fun retry(message:String){
        status.text=message
        if(ttsReady){tts?.speak(message,TextToSpeech.QUEUE_FLUSH,null,"retry");handler.postDelayed({if(running)listen()},(message.length*65L+900L).coerceAtLeast(1800L))}
        else handler.postDelayed({listen()},700)
    }
    private fun renderSummary(){
        summary.text=meals.joinToString("\n"){meal->
            val v=answers[meal]?:emptyMap()
            meal+" — Açlık: "+(v["fasting"]?.let{format(it)}?:"—")+" | Tokluk: "+(v["postmeal"]?.let{format(it)}?:"—")+" | İğne: "+(v["insulin"]?.let{format(it)+" ünite"}?:"—")
        }
    }
    private fun format(value:Double)=if(value%1.0==0.0)value.toInt().toString() else value.toString()
    private fun finishQuestions(){
        running=false;startButton.isEnabled=true;renderSummary();saveButton.visibility=android.view.View.VISIBLE
        status.text="Dört öğünün cevapları tamamlandı. Değerleri kontrol et; doğruysa tek tuşla kaydet."
        if(ttsReady)tts?.speak("Dört öğünün cevapları tamamlandı. Değerleri kontrol et. Doğruysa hepsini kaydet düğmesine bas.",TextToSpeech.QUEUE_FLUSH,null,"summary")
    }
    private fun saveAll(){
        val prefs=getSharedPreferences("AhmetWalk",MODE_PRIVATE)
        val all=try{JSONArray(prefs.getString("diabetes_records","[]"))}catch(_:Exception){JSONArray()}
        val now=System.currentTimeMillis()
        val dayStart=java.util.Calendar.getInstance().apply{set(java.util.Calendar.HOUR_OF_DAY,0);set(java.util.Calendar.MINUTE,0);set(java.util.Calendar.SECOND,0);set(java.util.Calendar.MILLISECOND,0)}.timeInMillis
        val kept=JSONArray()
        for(i in 0 until all.length()){
            val old=all.optJSONObject(i)?:continue
            val date=old.optLong("date")
            if(!(date>=dayStart&&date<dayStart+86400000L&&old.optString("source")=="home_voice_batch"))kept.put(old)
        }
        meals.forEach{meal->
            val v=answers[meal]?:emptyMap()
            if(v.isNotEmpty())kept.put(JSONObject().apply{
                put("id",now+kept.length());put("date",now);put("period",meal)
                put("glucose",v["fasting"]?:v["postmeal"]?:0.0)
                if(v.containsKey("fasting"))put("glucose_fasting",v["fasting"]!!)
                if(v.containsKey("postmeal"))put("glucose_postmeal",v["postmeal"]!!)
                put("glucose_unit","mg/dL");put("meal_state","Açlık ve tokluk")
                if(v.containsKey("insulin"))put("units",v["insulin"]!!)
                put("source","home_voice_batch")
            })
        }
        if(kept.length()==0){Toast.makeText(this,"Kaydedilecek bir bilgi bulunamadı.",Toast.LENGTH_LONG).show();return}
        if(prefs.edit().putString("diabetes_records",kept.toString()).commit()){
            Toast.makeText(this,"Günlük sesli kayıtlar kaydedildi.",Toast.LENGTH_LONG).show()
            if(ttsReady)tts?.speak("Kayıtlarını kaydettim.",TextToSpeech.QUEUE_FLUSH,null,"saved")
            finish()
        }else Toast.makeText(this,"Kayıt telefona yazılamadı. Tekrar dene.",Toast.LENGTH_LONG).show()
    }
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray){super.onRequestPermissionsResult(requestCode,permissions,grantResults);if(requestCode==71&&grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED)begin() else if(requestCode==71)status.text="Mikrofon izni verilmedi."}
    override fun onDestroy(){running=false;handler.removeCallbacksAndMessages(null);try{recognizer?.cancel();recognizer?.destroy()}catch(_:Exception){};tts?.stop();tts?.shutdown();super.onDestroy()}
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
}
