package com.ahmet.walk

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DiabetesTrackerActivity : Activity() {
    private val meals = listOf("Sabah", "Öğle", "Akşam", "Gece")
    private data class Fields(val fasting: EditText, val post: EditText, val insulin: EditText)
    private val fields = linkedMapOf<String, Fields>()
    private lateinit var history: LinearLayout
    private lateinit var chart: LinearLayout
    private lateinit var range: Spinner
    private val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr","TR"))

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); buildScreen(); refresh() }

    private fun buildScreen() {
        val root = LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(14),dp(16),dp(20)); setBackgroundColor(Color.rgb(241,246,243)) }
        root.addView(label("KAN ŞEKERİ VE İNSÜLİN TAKİBİ",22,true,Color.rgb(22,105,65)))
        root.addView(label("Açlık, tokluk ve uygulanan insülin kayıtları",13,false,Color.DKGRAY))
        val graph = card()
        graph.addView(label("GRAFİK VE DÖNEMSEL ANALİZ",14,true,Color.rgb(22,105,65)))
        range = Spinner(this).apply { adapter=ArrayAdapter(this@DiabetesTrackerActivity,android.R.layout.simple_spinner_dropdown_item,listOf("Haftalık","Aylık","Yıllık")) }
        graph.addView(range)
        range.onItemSelectedListener = object: AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?,view:android.view.View?,position:Int,id:Long) { refreshChart() }
        }
        val legend=LinearLayout(this).apply { orientation=0 }
        legend.addView(label("● Açlık",12,true,Color.rgb(28,117,83)))
        legend.addView(label("     ● Tokluk",12,true,Color.rgb(45,112,180)))
        graph.addView(legend)
        chart=LinearLayout(this).apply { orientation=1 }
        graph.addView(chart); root.addView(graph)

        val form=card()
        form.addView(label("GÜNLÜK KAYIT",14,true,Color.rgb(22,105,65)))
        form.addView(label("Sabah, öğle, akşam ve gece için açlık, tokluk ve insülin değerlerini sırayla gir. Boş alanlar kaydedilmez.",12,false,Color.DKGRAY))
        meals.forEach { meal ->
            val section=LinearLayout(this).apply {
                orientation=1; setPadding(dp(10),dp(9),dp(10),dp(10))
                background=android.graphics.drawable.GradientDrawable().apply { setColor(Color.rgb(247,250,248)); cornerRadius=dp(12).toFloat(); setStroke(dp(1),Color.rgb(225,234,228)) }
            }
            section.addView(label(meal.uppercase(Locale("tr","TR")),14,true,Color.rgb(22,105,65)))
            val f=numberInput("Açlık kan şekeri (mg/dL)")
            val p=numberInput("Tokluk kan şekeri (mg/dL)")
            val u=numberInput("İğne miktarı (ünite)")
            addField(section,"Açlık",f); addField(section,"Tokluk",p); addField(section,"İğne miktarı",u)
            fields[meal]=Fields(f,p,u)
            form.addView(section,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(9) })
        }
        form.addView(Button(this).apply {
            text="Günlük kayıtları kaydet"; isAllCaps=false; setTextColor(Color.WHITE); setBackgroundColor(Color.rgb(22,105,65))
            setOnClickListener { saveManualRecords() }
        },LinearLayout.LayoutParams(-1,dp(50)))
        root.addView(form)
        val hist=card(); hist.addView(label("KAYIT GEÇMİŞİ",14,true,Color.rgb(22,105,65)))
        history=LinearLayout(this).apply { orientation=1 }; hist.addView(history); root.addView(hist)
        root.addView(Button(this).apply { text="Geri dön"; isAllCaps=false; setOnClickListener { finish() } })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun saveManualRecords() {
        val now=System.currentTimeMillis()
        val additions=JSONArray()
        for ((meal,f) in fields) {
            val ft=f.fasting.text.toString().trim().replace(',','.')
            val pt=f.post.text.toString().trim().replace(',','.')
            val ut=f.insulin.text.toString().trim().replace(',','.')
            val fasting=if(ft.isBlank()) null else ft.toDoubleOrNull()
            val post=if(pt.isBlank()) null else pt.toDoubleOrNull()
            val units=if(ut.isBlank()) null else ut.toDoubleOrNull()
            if ((ft.isNotBlank()&&(fasting==null||fasting !in 20.0..800.0)) ||
                (pt.isNotBlank()&&(post==null||post !in 20.0..800.0)) ||
                (ut.isNotBlank()&&(units==null||units !in 0.0..300.0))) {
                Toast.makeText(this,meal+" satırındaki değerleri kontrol et.",Toast.LENGTH_LONG).show(); return
            }
            if(fasting==null&&post==null&&units==null) continue
            additions.put(JSONObject().apply {
                put("id",now+additions.length())
                put("date",now)
                put("period",meal)
                put("glucose",fasting?:post?:0.0)
                if(fasting!=null)put("glucose_fasting",fasting)
                if(post!=null)put("glucose_postmeal",post)
                put("glucose_unit","mg/dL")
                put("meal_state","Açlık ve tokluk")
                if(units!=null)put("units",units)
                put("source","manual")
            })
        }
        if(additions.length()==0){Toast.makeText(this,"Önce en az bir kutucuğu doldur.",Toast.LENGTH_LONG).show();return}
        val all=readRecords()
        for(i in 0 until additions.length()) all.put(additions.getJSONObject(i))
        val ok=getSharedPreferences("AhmetWalk",MODE_PRIVATE).edit().putString("diabetes_records",all.toString()).commit()
        if(ok){fields.values.forEach{it.fasting.text.clear();it.post.text.clear();it.insulin.text.clear()};refresh();Toast.makeText(this,additions.length().toString()+" öğün kaydedildi.",Toast.LENGTH_SHORT).show()}
        else Toast.makeText(this,"Kayıt kaydedilemedi.",Toast.LENGTH_LONG).show()
    }

    private fun record(id:Long,meal:String,glucose:Double,state:String,units:Double?)=JSONObject().apply {
        put("id",id);put("date",System.currentTimeMillis());put("period",meal);put("glucose",glucose)
        put("glucose_unit","mg/dL");put("meal_state",state);if(units!=null)put("units",units);put("source","manual")
    }

    private fun readRecords()=try { JSONArray(getSharedPreferences("AhmetWalk",MODE_PRIVATE).getString("diabetes_records","[]")) } catch(_:Exception){JSONArray()}
    private fun refresh() {
        if(!::history.isInitialized)return
        refreshChart();history.removeAllViews()
        val records=readRecords()
        val sorted=(0 until records.length()).mapNotNull{records.optJSONObject(it)}.sortedByDescending{it.optLong("date")}
        if(sorted.isEmpty()){history.addView(label("Henüz kayıt yok.",14,false,Color.GRAY));return}
        sorted.take(100).forEach { r ->
            val fasting=if(r.has("glucose_fasting"))r.optDouble("glucose_fasting").toString()+" mg/dL" else "—"
            val post=if(r.has("glucose_postmeal"))r.optDouble("glucose_postmeal").toString()+" mg/dL" else "—"
            val g=r.optDouble("glucose",0.0)
            val glucoseText=if(r.has("glucose_fasting")||r.has("glucose_postmeal"))"Açlık: "+fasting+" • Tokluk: "+post
                else if(g>0)r.optString("meal_state")+": "+g+" mg/dL" else "Kan şekeri ölçümü yok"
            val dose=if(r.has("units"))r.optDouble("units").toString()+" ünite" else "Girilmedi"
            val item=label(dateFormat.format(Date(r.optLong("date")))+" • "+r.optString("period")+"\n"+glucoseText+"\nİğne: "+dose,13,false,Color.rgb(45,65,50))
            item.setPadding(dp(10),dp(10),dp(10),dp(10))
            item.background=android.graphics.drawable.GradientDrawable().apply{setColor(Color.WHITE);cornerRadius=dp(10).toFloat();setStroke(dp(1),Color.rgb(225,234,228))}
            history.addView(item,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(7)})
        }
    }
    private fun refreshChart() {
        if(!::chart.isInitialized||!::range.isInitialized)return
        chart.removeAllViews()
        val days=when(range.selectedItemPosition){1->30;2->365;else->7}
        val records=readRecords()
        chart.addView(DiabetesChartView(this,records,days),LinearLayout.LayoutParams(-1,dp(220)))
        val cutoff=System.currentTimeMillis()-days*86400000L
        val fasting=mutableListOf<Double>();val post=mutableListOf<Double>();var insulin=0.0
        for(i in 0 until records.length()){
            val r=records.optJSONObject(i)?:continue
            if(r.optLong("date")<cutoff)continue
            val g=r.optDouble("glucose",0.0)
            if(g>0&&r.optString("meal_state").contains("Açlık"))fasting.add(g)
            if(g>0&&r.optString("meal_state").contains("Tokluk"))post.add(g)
            if(r.has("units"))insulin+=r.optDouble("units",0.0)
        }
        fun stats(name:String,values:List<Double>):String {
            if(values.isEmpty())return name+": kayıt yok"
            return name+" ort. "+String.format(Locale("tr","TR"),"%.1f",values.average())+" • min "+values.minOrNull()+" • max "+values.maxOrNull()+" mg/dL"
        }
        chart.addView(label(stats("Açlık",fasting)+"\n"+stats("Tokluk",post)+"\nKayıtlı insülin toplamı: "+String.format(Locale("tr","TR"),"%.1f",insulin)+" ünite",12,false,Color.DKGRAY))
    }
    private fun card()=LinearLayout(this).apply{orientation=1;setPadding(dp(13),dp(12),dp(13),dp(12));background=android.graphics.drawable.GradientDrawable().apply{setColor(Color.WHITE);cornerRadius=dp(14).toFloat();setStroke(dp(1),Color.rgb(225,234,228))};layoutParams=LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)}}
    private fun label(s:String,size:Int,bold:Boolean,color:Int)=TextView(this).apply{text=s;textSize=size.toFloat();setTextColor(color);if(bold)typeface=Typeface.DEFAULT_BOLD;setPadding(0,dp(4),0,dp(4))}
    private fun numberInput(h:String)=EditText(this).apply{hint=h;textSize=14f;isSingleLine=true;inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL;setPadding(dp(10),dp(7),dp(10),dp(7));background=android.graphics.drawable.GradientDrawable().apply{setColor(Color.WHITE);cornerRadius=dp(8).toFloat();setStroke(dp(1),Color.rgb(210,220,214))}}
    private fun addField(parent:LinearLayout,name:String,input:EditText){parent.addView(label(name,12,false,Color.DKGRAY));parent.addView(input,LinearLayout.LayoutParams(-1,dp(45)))}
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
}
