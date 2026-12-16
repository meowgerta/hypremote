@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
package dev.touchlink.pad

import android.app.Activity
import android.os.Bundle
import android.view.*
import android.widget.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.Camera
import android.Manifest.permission.CAMERA
import android.content.pm.PackageManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlin.math.*
import kotlin.concurrent.thread

class Main : Activity() {
    private lateinit var colors:Palette
    private val vault by lazy { Vault(this) }
    private lateinit var root:LinearLayout
    private var link:Link?=null
    private var camera:Camera?=null
    private var scanning=false
    private var saved:String?=null
    private var draft=""
    private var field:EditText?=null
    private var mode=0
    private var mask=0
    private var auto=false
    private var pendingText:String?=null
    private var area:FrameLayout?=null
    private val tabs=mutableListOf<TextView>()

    private var sensitivity=100
    private var collapse=false
    private var idleSeconds=5
    private var navActivity:((Boolean)->Unit)?=null
    private var homeTheme=0 to true
    private var tapClick=true
    private var reverseScroll=false
    private var stayAwake=true
    private var reconnect=true
    private var showHint=true
    private var floating=false
    override fun dispatchTouchEvent(ev:MotionEvent):Boolean{
        if(!inSettings && connected && (ev.actionMasked==MotionEvent.ACTION_DOWN ||
            ev.actionMasked==MotionEvent.ACTION_UP || ev.actionMasked==MotionEvent.ACTION_CANCEL))
            navActivity?.invoke(ev.actionMasked==MotionEvent.ACTION_DOWN)
        return super.dispatchTouchEvent(ev)
    }
    private var showLabels=true
    private var holding=true
    private var holdDelay=300
    private val mouseHold=MouseHold()
    private var settingsTab=0
    private val brand by lazy { runCatching { Typeface.createFromAsset(assets,"brand.ttf") }.getOrDefault(Typeface.DEFAULT_BOLD) }
    private fun symbol(name:String,tone:Int)=getDrawable(resources.getIdentifier(name,"drawable",packageName))!!.mutate().apply{setTint(tone)}
    private fun iconButton(icon:String,label:String,action:()->Unit)=ImageButton(this).apply{
        contentDescription=label
        tooltipText=label
        val name=when(icon){"settings"->"settings";"back_arrow"->"arrow_back";"restore"->"restart_alt";"send"->"send";"dialpad"->"dialpad";"sync"->"sync";else->"phonelink_erase"}
        setImageDrawable(if(icon=="remove_pc")symbol("remove_pc",colors.ink) else mdIcon(name,colors.ink))
        background=pressable(Color.TRANSPARENT,24)
        val inset=dp(if(icon=="settings")13 else 12)
        if(icon=="settings"){background=pressable(colors.track,19);setColorFilter(colors.onTrack)}
        setPadding(inset,inset,inset,inset)
        scaleType=ImageView.ScaleType.FIT_CENTER
        setOnClickListener{performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);action()}
    }
    private fun header(content:View,connected:Boolean=false):LinearLayout {
        val top=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
        if(connected)top.addView(iconButton("back_arrow",tr("Отключиться и вернуться", "Disconnect and go back")){
            back.goBack()
        },LinearLayout.LayoutParams(dp(48),dp(48)))
        top.addView(content,LinearLayout.LayoutParams(0,-1,1f).apply{leftMargin=dp(6);rightMargin=dp(4)})
        top.addView(iconButton("settings",tr("Настройки", "Settings")){hideIme();showSettings()},LinearLayout.LayoutParams(dp(52),dp(52)))
        return top
    }
    private var inSettings=false
    private var themeChoice=0
    private fun applyColors(){
        colors=Palette(this,themeChoice,dynamic)
        stage.setBackgroundColor(colors.bg)
        root.setBackgroundColor(colors.bg)
        window.statusBarColor=colors.bg;window.navigationBarColor=colors.bg
        window.decorView.systemUiVisibility=if(colors.night)0 else
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }
    private fun leaveSettings(){
        val page=previousPage
        inSettings=false;saveControls();previousPage=null
        if(link==null && page!=null && homeTheme==(themeChoice to dynamic)){
            back.enable(false);stage.removeAllViews();root=page
            root.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            stage.addView(root,FrameLayout.LayoutParams(-1,-1))
            return
        }
        switchPage()
        val active=link
        if(active!=null)pad(active) else home()
    }
    private fun section():LinearLayout=column().apply{
        background=shape(colors.high,32)
        setPadding(dp(24),dp(24),dp(24),dp(20))
    }
    private var dynamic=true
    private var accelerated=false
    private var repeatEnabled=true
    private var repeatDelay=450
    private var repeatRate=12
    private val repeatKey=RepeatKey()
    private var dialogOpen:android.app.Dialog?=null
    private var menu:PopupWindow?=null
    private val wide get()=resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE
    private val names get()=listOf(tr("Авто", "System"),tr("Светлая", "Light"),tr("Тёмная", "Dark"),tr("Чисто чёрная", "Pure black"))
    private fun values()=intArrayOf(sensitivity,if(accelerated)1 else 0,if(repeatEnabled)1 else 0,repeatDelay,repeatRate)
    private var recorded=values()
    private val revisions=LongArray(5){1L}
    private fun snapshot()=recorded.indices.joinToString(","){ "${recorded[it]}:${revisions[it]}" }
    private fun receiveSettings(data:String,l:Link){
        if(link!==l)return
        val parts=data.split(',')
        if(parts.size!=5)return
        val limits=listOf(1..200,0..1,0..1,200..1000,2..30)
        val remote=IntArray(5)
        val times=LongArray(5)
        for(i in parts.indices){
            remote[i]=parts[i].substringBefore(':').toIntOrNull() ?: return
            times[i]=parts[i].substringAfter(':').toLongOrNull() ?: return
            if(remote[i] !in limits[i] || times[i] !in 0L..253402300799999L)return
        }
        if(remote[3]%25!=0)return
        val before=values()
        if(!before.contentEquals(recorded))return
        if(times.indices.none{times[it]>revisions[it]})return
        for(i in recorded.indices)if(times[i]>revisions[i] && recorded[i]==before[i]){
            recorded[i]=remote[i];revisions[i]=times[i]
        }
        sensitivity=recorded[0];accelerated=recorded[1]==1;repeatEnabled=recorded[2]==1
        repeatDelay=recorded[3];repeatRate=recorded[4]
        saveControls()
        if(before.contentEquals(recorded))return
        if(inSettings)showSettings() else if(connected && (2..4).any{before[it]!=recorded[it]})showMode(l)
    }
    private fun saveControls(){
        val now=values()
        for(i in now.indices)if(now[i]!=recorded[i])revisions[i]=maxOf(System.currentTimeMillis(),revisions[i]+1)
        recorded=now
        if(android.os.Build.VERSION.SDK_INT>=29)link?.controls=snapshot()
        getPreferences(0).edit().putInt("sensitivity",sensitivity).putBoolean("boost",accelerated)
            .putBoolean("tapClick",tapClick).putBoolean("reverseScroll",reverseScroll)
            .putBoolean("stayAwake",stayAwake).putBoolean("reconnect",reconnect).putBoolean("showHint",showHint)
            .putBoolean("collapse",collapse).putInt("idleSeconds",idleSeconds).putBoolean("float",floating).putBoolean("labels",showLabels).putBoolean("hold",holding).putInt("holdDelay",holdDelay)
            .putBoolean("repeat",repeatEnabled).putInt("delay",repeatDelay).putInt("rate",repeatRate)
            .apply{for(i in revisions.indices)putLong("sync$i",revisions[i])}.putInt("theme",themeChoice).putBoolean("dynamicRoles",dynamic).apply()
    }
    private fun updates(){
        val dialog=android.app.Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val card=section()
        val installed=packageManager.getPackageInfo(packageName,0).versionName.orEmpty()
        val baked=runCatching{assets.open("updates.txt").bufferedReader().use{it.readText().trim()}}.getOrDefault("")
        val prefs=getPreferences(0)
        val repo=baked.ifEmpty{prefs.getString("updateRepo","").orEmpty()}
        val title=text(tr("Обновления", "Updates"),23).apply{leading("sync",colors.primary);gravity=Gravity.START or Gravity.CENTER_VERTICAL}
        card.put(title,44,gap=0)
        card.put(text("hypremote  $installed",16,colors.primary).apply{gravity=Gravity.START},-1)
        val source=themedInput().apply{
            setSingleLine()
            hint=tr("владелец/репозиторий", "owner/repository")
            setText(repo)
            textSize=16f
            background=fieldShape(colors)
            setPadding(dp(12),0,dp(12),0)
            inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        if(baked.isEmpty())card.put(source,54,gap=16)
        val details=text(if(repo.isEmpty())tr("Укажите публичный репозиторий hypremote на GitHub. Принимаются только обновления с той же подписью.", "Enter the public GitHub repository for hypremote. Only updates signed with the same key are accepted.")
            else tr("Стабильные версии с GitHub · $repo", "Stable releases from GitHub · $repo"),15,colors.muted).apply{
            gravity=Gravity.START;accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        card.put(details,-1,gap=14)
        val progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{
            isIndeterminate=true;visibility=View.GONE
            indeterminateTintList=android.content.res.ColorStateList.valueOf(colors.primary)
        }
        card.put(progress,10,gap=10)
        var release:Updates.Release?=null
        val action=button(tr("Проверить", "Check"),true){}
        fun busy(value:Boolean){
            action.isEnabled=!value;action.alpha=if(value).6f else 1f
            source.isEnabled=!value && release==null
            progress.visibility=if(value)View.VISIBLE else View.GONE
        }
        fun fail(e:Exception){
            if(!dialog.isShowing)return
            busy(false)
            details.text=when(e){
                is Updates.Problem->e.message
                is java.io.IOException->tr("Не удалось связаться с GitHub. Проверьте сеть и повторите.", "Couldn’t reach GitHub. Check your connection and try again.")
                else->tr("Не удалось проверить или установить обновление.", "Couldn’t check for or install the update.")
            }
        }
        action.setOnClickListener{
            val target=source.text.toString().trim().removePrefix("https://github.com/").trimEnd('/')
            if(!Updates.valid(target)){source.error=tr("Укажите владельца и имя репозитория", "Enter the repository owner and name");return@setOnClickListener}
            val next=release
            if(next!=null && !packageManager.canRequestPackageInstalls()){
                details.text=tr("Разрешите установку из hypremote, затем вернитесь и нажмите «Установить».", "Allow installs from hypremote, then return and tap Install.")
                try{startActivity(Updates.permission(this))}catch(e:Exception){fail(e)}
                return@setOnClickListener
            }
            busy(true)
            if(next==null){
                prefs.edit().putString("updateRepo",target).apply()
                details.text=tr("Проверяем GitHub Releases…", "Checking GitHub Releases…")
                thread(isDaemon=true){
                    try{
                        val found=Updates.check(target,installed)
                        runOnUiThread{
                            if(!dialog.isShowing)return@runOnUiThread
                            release=found
                            busy(false)
                            if(found==null)details.text=tr("Установлена актуальная версия.", "You’re up to date.")
                            else{
                                details.text=tr("Доступна ${found.version} · ${(found.size+1023)/1024} КБ\nAndroid запросит подтверждение установки.", "Version ${found.version} available · ${(found.size+1023)/1024} KB\nAndroid will ask you to confirm installation.")
                                action.text=tr("Установить", "Install")
                            }
                        }
                    }catch(e:Exception){runOnUiThread{fail(e)}}
                }
            }else{
                details.text=tr("Загружаем APK и проверяем подпись…", "Downloading the APK and verifying its signature…")
                thread(isDaemon=true){
                    try{
                        val file=Updates.download(applicationContext,next)
                        runOnUiThread{
                            if(!dialog.isShowing || dialog.window?.decorView?.hasWindowFocus()!=true){
                                file.delete();busy(false);details.text=tr("Повторите установку в открытом приложении.", "Reopen the app and try installing again.")
                                return@runOnUiThread
                            }
                            thread(isDaemon=true){
                                try{
                                    Updates.install(applicationContext,file)
                                    runOnUiThread{dialog.dismiss()}
                                }catch(e:Exception){runOnUiThread{fail(e)}}
                                finally{file.delete()}
                            }
                        }
                    }catch(e:Exception){runOnUiThread{fail(e)}}
                }
            }
        }
        card.put(action,54,gap=20)
        card.put(button(tr("Закрыть", "Close")){dialog.dismiss()},48,gap=6)
        showDialogCard(dialog,card)
    }
    private fun showSettings(changedToggle:String?=null){
        mouseHold.releaseAll();repeatKey.stop()
        storeDraft()
        if(!inSettings){
            homeTheme=themeChoice to dynamic
            previousPage=root
            switchPage()
            reveal(root,42)
            back.enable(true)
        }
        inSettings=true
        val old=root.getChildAt(0) as? ScrollView
        val scroll=old ?: ScrollView(this).apply{isVerticalScrollBarEnabled=false}
        val y=scroll.scrollY
        val content=column().apply{setPadding(dp(1),0,dp(1),dp(22))}
        val top=LinearLayout(this)
        top.addView(iconButton("back_arrow",tr("Назад", "Back")){back.goBack()},LinearLayout.LayoutParams(dp(48),dp(48)))
        top.gravity=Gravity.CENTER_VERTICAL
        top.addView(text(tr("Настройки", "Settings"),24).apply{letterSpacing=-.025f},LinearLayout.LayoutParams(0,-1,1f))
        top.addView(iconButton("sync",tr("Обновления", "Updates")){updates()}.apply{
            background=pressable(colors.tint,18)
            setColorFilter(colors.onTint)
        },LinearLayout.LayoutParams(dp(48),dp(48)))
        content.put(top,48,gap=0)
        fun label(s:String,size:Int,color:Int)=text(s,size,color).apply{
            gravity=Gravity.START or Gravity.CENTER_VERTICAL
        }
        val sections=listOf(tr("Тачпад", "Touchpad"),tr("Клавиатура", "Keyboard"),tr("Внешний вид", "Appearance"))
        val bar=line(*sections.mapIndexed{i,name->
            val chosen=i==settingsTab
            button(name){if(i!=settingsTab){settingsTab=i;scroll.scrollTo(0,0);showSettings()}}.apply{
                isSelected=chosen
                setTextColor(if(chosen)colors.onTint else colors.muted)
                background=pressable(if(chosen)colors.tint else colors.surface,if(chosen||i==0)26 else 6,if(chosen||i==2)26 else 6)
                setAutoSizeTextTypeUniformWithConfiguration(10,14,1,2)
                setPadding(dp(4),0,dp(4),0)
            }
        }.toTypedArray())
        content.put(bar,48,gap=10)
        val groupContent=content
        fun refresh(changed:String?=null){
            saveControls()
            if(changed==null || changed=="Material You")applyColors()
            showSettings(changed)
        }
        fun group(s:String){
            if(groupContent.childCount>3)groupContent.put(View(this).apply{setBackgroundColor(colors.outline)},1,gap=20)
            groupContent.put(label(s,14,colors.primary).apply{
                leading(when(s){tr("Язык", "Language")->"language";tr("Нижняя панель", "Navigation bar")->"tune";tr("Подключение", "Connection")->"devices";tr("Кнопки мыши", "Mouse buttons")->"mouse";tr("Тачпад", "Touchpad")->"touchpad_mouse";tr("Тема", "Theme")->"palette";else->"keyboard"},colors.primary,21)
                setPadding(dp(12),0,0,0)
            },32,gap=18)
            groupContent.put(Space(this),2,gap=0)
        }
        fun tile(first:Boolean,last:Boolean):LinearLayout{
            val card=column().apply{
                val a=dp(if(first)26 else 5).toFloat()
                val b=dp(if(last)26 else 5).toFloat()
                background=GrainRipple(colors.surface,floatArrayOf(a,a,a,a,b,b,b,b),resources.displayMetrics.density)
                setPadding(dp(18),dp(15),dp(16),dp(15))
                minimumHeight=dp(68)
            }
            groupContent.put(card,-1,gap=3)
            return card
        }
        fun tileRow(card:LinearLayout,main:View,control:View,controlWidth:Int){
            val row=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL;minimumHeight=dp(40)}
            row.addView(main,LinearLayout.LayoutParams(0,-2,1f))
            row.addView(control,LinearLayout.LayoutParams(dp(controlWidth),dp(44)).apply{leftMargin=dp(6)})
            card.gravity=Gravity.CENTER_VERTICAL
            card.put(row,-1,gap=0)
        }
        fun toggle(name:String,description:String,on:Boolean,first:Boolean,last:Boolean,change:(Boolean)->Unit){
            val card=tile(first,last)
            val copy=column()
            copy.put(label(name,16,colors.ink),-1,gap=0)
            copy.put(label(description,14,colors.muted).apply{typeface=Typeface.create("sans-serif-medium",0)},-1,gap=5)
            tileRow(card,copy,Toggle(this,colors,on,changedToggle==name),52)
            card.contentDescription="$name. $description"
            card.accessibilityDelegate=object:View.AccessibilityDelegate(){
                override fun onInitializeAccessibilityNodeInfo(host:View,node:android.view.accessibility.AccessibilityNodeInfo){
                    super.onInitializeAccessibilityNodeInfo(host,node)
                    node.className="android.widget.Switch";node.isCheckable=true;node.isChecked=on
                }
            }
            card.isFocusable=true
            card.setOnClickListener{it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);change(!on);refresh(name)}
        }
        fun slider(name:String,minimum:Int,maximum:Int,initial:Int,default:Int,unit:String,first:Boolean,last:Boolean,step:Int=1,change:(Int)->Unit){
            val card=tile(first,last)
            val copy=column()
            val number=label("$initial $unit",if(unit=="%")24 else 19,colors.primary).apply{letterSpacing=-.02f}
            val rail=Rail(this,colors,minimum,step,when(unit){"%"->25;tr("мс", "ms")->100;tr("с", "s")->2;else->5}).apply{
                min=0;max=(maximum-minimum)/step;progress=(initial-minimum)/step
                contentDescription=name
            }
            copy.put(label(name,16,colors.ink),-1,gap=0)
            copy.put(number,-1,gap=2)
            val reset=iconButton("restore",tr("Сбросить до $default $unit", "Reset to $default $unit")){
                rail.progress=(default-minimum)/step
                saveControls()
            }
            reset.setColorFilter(colors.muted)
            tileRow(card,copy,reset,44)
            if(unit=="%"){
                val pen=mdIcon("edit",colors.primary)
                pen.setBounds(0,0,dp(18),dp(18))
                number.setCompoundDrawables(null,null,pen,null);number.compoundDrawablePadding=dp(6)
                (number.layoutParams as LinearLayout.LayoutParams).width=-2
                copy.contentDescription=tr("Ввести чувствительность вручную, $initial %", "Enter sensitivity manually, $initial%")
                copy.setOnClickListener{editSensitivity{n->rail.progress=n-minimum;saveControls()}}
            }
            fun available(v:View,enabled:Boolean){
                v.isEnabled=enabled
                v.alpha=if(enabled)1f else .26f
            }
            fun adjust(amount:Int)=button(if(amount<0)"−" else "+"){
                rail.progress=(rail.progress+amount).coerceIn(0,rail.max)
                saveControls()
            }.apply{
                contentDescription=if(amount<0)tr("Уменьшить на 5 %", "Decrease by 5%") else tr("Увеличить на 5 %", "Increase by 5%")
                setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE)
                textSize=23f
                background=pressable(colors.tint,15)
                setTextColor(colors.onTint)
            }
            val minus=if(unit=="%")adjust(-5)else null
            val plus=if(unit=="%")adjust(5)else null
            fun enableControls(v:Int){
                available(reset,v!=default)
                minus?.let{available(it,v>minimum)}
                plus?.let{available(it,v<maximum)}
            }
            enableControls(initial)
            rail.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onProgressChanged(view:SeekBar,n:Int,user:Boolean){
                    val v=minimum+n*step
                    change(v);enableControls(v);number.text="$v $unit"
                    if(unit=="%")copy.contentDescription=tr("Ввести чувствительность вручную, $v %", "Enter sensitivity manually, $v%")
                    if(android.os.Build.VERSION.SDK_INT>=30)view.stateDescription=number.text
                }
                override fun onStartTrackingTouch(view:SeekBar){}
                override fun onStopTrackingTouch(view:SeekBar){saveControls()}
            })
            if(minus!=null && plus!=null){
                val controls=LinearLayout(this).apply{
                    gravity=Gravity.CENTER_VERTICAL
                    addView(minus,LinearLayout.LayoutParams(dp(44),dp(44)))
                    addView(rail,LinearLayout.LayoutParams(0,-1,1f).apply{leftMargin=dp(8);rightMargin=dp(8)})
                    addView(plus,LinearLayout.LayoutParams(dp(44),dp(44)))
                }
                card.put(controls,52,gap=8)
            }else card.put(rail,48,gap=5)
        }
        if(settingsTab==0){
        group(tr("Тачпад", "Touchpad"))
        slider(tr("Чувствительность", "Sensitivity"),1,200,sensitivity,100,"%",true,false){sensitivity=it}
        toggle(tr("Ускорение курсора", "Pointer acceleration"),tr("Быстрый взмах перемещает курсор дальше", "Swipe faster to move the pointer farther"),accelerated,false,false){accelerated=it}
        toggle(tr("Обратная прокрутка", "Reverse scrolling"),tr("Менять направление жеста двумя пальцами", "Reverse the direction of two-finger scrolling"),reverseScroll,false,false){reverseScroll=it}
        toggle(tr("Подсказка на тачпаде", "Gesture hints"),tr("Показывать доступные жесты", "Show available gestures on the touchpad"),showHint,false,true){showHint=it}
        group(tr("Кнопки мыши", "Mouse buttons"))
        toggle(tr("Клик касанием", "Tap to click"),tr("Одно касание тачпада нажимает ЛКМ", "Tap the touchpad once to left-click"),tapClick,true,false){tapClick=it}
        if(android.os.Build.VERSION.SDK_INT>=29){
            toggle(tr("Удержание ЛКМ и ПКМ", "Hold mouse buttons"),tr("Удерживайте кнопку и двигайте курсор другим пальцем", "Hold a button and move the pointer with another finger"),holding,false,!holding){holding=it}
            if(holding)slider(tr("Задержка удержания", "Hold delay"),0,800,holdDelay,300,tr("мс", "ms"),false,true,25){holdDelay=it}
        }else tile(true,true).put(label(tr("Для удержания нужен Android 10 или новее", "Holding requires Android 10 or later"),15,colors.muted),-1)
        }else if(settingsTab==1){
        group(tr("Клавиатура", "Keyboard"))
        toggle(tr("Повтор Backspace", "Repeat Backspace"),tr("Удалять символы, пока клавиша нажата", "Keep deleting while the key is held"),repeatEnabled,true,!repeatEnabled){repeatEnabled=it}
        if(repeatEnabled){
            slider(tr("Задержка до повтора", "Repeat delay"),200,1000,repeatDelay,450,tr("мс", "ms"),false,false,25){repeatDelay=it}
            slider(tr("Скорость удаления", "Delete speed"),2,30,repeatRate,12,tr("симв/с", "chars/s"),false,true){repeatRate=it}
        }
        }else{
        group(tr("Тема", "Theme"))
        val themeCard=tile(true,android.os.Build.VERSION.SDK_INT<31)
        val fixedDark=!dynamic && android.os.Build.VERSION.SDK_INT>=31
        val selected=label(names[if(fixedDark)2 else themeChoice],15,colors.primary).apply{
            setCompoundDrawablesWithIntrinsicBounds(null,null,symbol("expand_more",colors.primary),null)
            compoundDrawablePadding=dp(4)
            gravity=Gravity.END or Gravity.CENTER_VERTICAL
            maxLines=1;setAutoSizeTextTypeUniformWithConfiguration(11,15,1,2)
        }
        tileRow(themeCard,label(tr("Режим темы", "Theme mode"),16,colors.ink),selected,125)
        if(fixedDark){
            selected.setCompoundDrawables(null,null,null,null)
            themeCard.alpha=.6f
        }else themeCard.setOnClickListener{optionMenu(selected,names,themeChoice,true){i->themeChoice=i;refresh()}}
        if(android.os.Build.VERSION.SDK_INT>=31){
            toggle("Material You",if(dynamic)tr("Использовать системные цвета", "Use system colors") else tr("Выключено · нейтральная тёмная тема", "Off · Neutral dark theme"),dynamic,false,true){dynamic=it}
        }
        group(tr("Язык", "Language"))
        val languages=listOf(tr("Системный","System"),"Русский","English")
        val languageCard=tile(true,true)
        val language=label(languages[Language.choice],15,colors.primary).apply{
            setCompoundDrawablesWithIntrinsicBounds(null,null,symbol("expand_more",colors.primary),null)
            compoundDrawablePadding=dp(4)
            gravity=Gravity.END or Gravity.CENTER_VERTICAL
            maxLines=1
            setAutoSizeTextTypeUniformWithConfiguration(11,15,1,2)
        }
        tileRow(languageCard,label(tr("Язык приложения","App language"),16,colors.ink),language,135)
        languageCard.setOnClickListener{
            optionMenu(language,languages,Language.choice,false){i->
                if(i!=Language.choice){
                    Language.set(this,i)
                    previousPage=null
                    showSettings()
                }
            }
        }
        group(tr("Нижняя панель", "Navigation bar"))
        toggle(tr("Плавающая панель", "Floating bar"),tr("Компактная панель с тенью", "Compact bar with a shadow"),floating,true,false){floating=it}
        toggle(tr("Подписи", "Labels"),tr("Показывать названия под значками", "Show names below icons"),showLabels,false,!floating){showLabels=it}
        if(floating){
            toggle(tr("Сворачивать панель", "Collapse bar"),tr("Оставлять одну кнопку при бездействии", "Show a single button when idle"),collapse,false,!collapse){collapse=it}
            if(collapse)slider(tr("Через сколько свернуть", "Collapse after"),2,15,idleSeconds,5,tr("с", "s"),false,true){idleSeconds=it}
        }
        }
        if(settingsTab==0){
            group(tr("Подключение", "Connection"))
            toggle(tr("Подключаться при возврате", "Reconnect on return"),tr("Восстанавливать прерванный сеанс с ПК", "Resume the last session with your PC"),reconnect,true,false){reconnect=it}
            toggle(tr("Не гасить экран", "Keep screen on"),tr("Пока открыт пульт управления", "While the remote is open"),stayAwake,false,true){stayAwake=it}
        }
        scroll.removeAllViews()
        scroll.addView(content)
        if(old==null)root.put(scroll,0,1f,0)
        if(y>0)content.addOnLayoutChangeListener(object:View.OnLayoutChangeListener{
            override fun onLayoutChange(v:View,l:Int,t:Int,r:Int,b:Int,ol:Int,ot:Int,or:Int,ob:Int){
                v.removeOnLayoutChangeListener(this);scroll.scrollTo(0,y)
            }
        })
    }
    private fun optionMenu(anchor:TextView,names:List<String>,current:Int,previewTheme:Boolean,select:(Int)->Unit){
        val panel=column().apply{
            setPadding(dp(5),dp(6),dp(5),dp(6))
        }
        val visible=Rect()
        root.getWindowVisibleDisplayFrame(visible)
        val loc=IntArray(2)
        root.getLocationOnScreen(loc)
        val bounds=Rect(loc[0],loc[1],loc[0]+root.width,loc[1]+root.height)
        if(!visible.isEmpty)bounds.intersect(visible)
        bounds.inset(dp(10),dp(8))
        val rowHeight=((bounds.height()-dp(12))/names.size-dp(2)).coerceIn(dp(44),dp(52))
        val menuHeight=(rowHeight+dp(2))*names.size+dp(12)
        val width=min(dp(262),bounds.width())
        val height=min(menuHeight,bounds.height())
        val scroll=ScrollView(this).apply{
            background=shape(colors.surface,26)
            clipToOutline=true
            addView(panel)
        }
        val popup=PopupWindow(scroll,width,height,true)
        menu=popup
        popup.elevation=dp(12).toFloat()
        popup.isOutsideTouchable=true
        popup.setBackgroundDrawable(shape(colors.surface,26))
        val bright=colors.lightSample
        val dim=colors.darkSample
        val samples=listOf(bright to dim,bright to bright,dim to dim,Color.BLACK to Color.BLACK)
        for(i in names.indices){
            val active=i==current
            val row=LinearLayout(this).apply{
                gravity=Gravity.CENTER_VERTICAL
                setPadding(dp(11),0,dp(8),0)
                background=pressable(if(active)colors.track else Color.TRANSPARENT,26)
                isSelected=active
                isFocusable=true
            }
            if(active)row.addView(ImageView(this).apply{
                setImageDrawable(mdIcon("check",colors.onTrack))
                importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },LinearLayout.LayoutParams(dp(30),dp(26)))
            else if(previewTheme){
                val preview=LinearLayout(this).apply{
                    background=shape(samples[i].first,10);clipToOutline=true
                    for(color in listOf(samples[i].first,samples[i].second))addView(View(this@Main).apply{setBackgroundColor(color)},LinearLayout.LayoutParams(0,-1,1f))
                }
                row.addView(preview,LinearLayout.LayoutParams(dp(62),dp(32)))
            }
            row.addView(text(names[i],15,if(active)colors.onTrack else colors.ink).apply{
                gravity=Gravity.START or Gravity.CENTER_VERTICAL
                maxLines=1
                setAutoSizeTextTypeUniformWithConfiguration(11,15,1,2)
            },LinearLayout.LayoutParams(0,-1,1f).apply{leftMargin=dp(10)})
            row.setOnClickListener{popup.dismiss();select(i)}
            panel.addView(row,LinearLayout.LayoutParams(-1,rowHeight).apply{topMargin=dp(2)})
        }
        anchor.setCompoundDrawablesWithIntrinsicBounds(null,null,symbol("expand_less",colors.primary),null)
        popup.setOnDismissListener{
            anchor.setCompoundDrawablesWithIntrinsicBounds(null,null,symbol("expand_more",colors.primary),null)
            menu=null
        }
        anchor.getLocationOnScreen(loc)
        val x=(loc[0]+anchor.width-width).coerceIn(bounds.left,bounds.right-width)
        val y=(loc[1]+anchor.height/2-height/2).coerceIn(bounds.top,bounds.bottom-height)
        val decor=IntArray(2)
        window.decorView.getLocationOnScreen(decor)
        popup.showAtLocation(root,Gravity.TOP or Gravity.LEFT,x-decor[0],y-decor[1])
        reveal(scroll)
    }
    private fun editSensitivity(apply:(Int)->Unit){
        val dialog=android.app.Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val card=section()
        card.put(text(tr("Чувствительность", "Sensitivity"),22),-1)
        card.put(text(tr("От 1 до 200 %", "From 1 to 200%"),15,colors.muted),-1)
        val field=themedInput().apply{
            inputType=android.text.InputType.TYPE_CLASS_NUMBER
            isSingleLine=true;imeOptions=EditorInfo.IME_ACTION_DONE
            filters=arrayOf(android.text.InputFilter.LengthFilter(3))
            setText(sensitivity.toString());selectAll();setTextColor(colors.ink)
            background=fieldShape(colors);gravity=Gravity.CENTER;textSize=26f
        }
        card.put(field,58,gap=16)
        fun commit(){
            val n=field.text.toString().toIntOrNull()
            if(n==null || n !in 1..200){field.error=tr("Введите число от 1 до 200", "Enter a number from 1 to 200");return}
            apply(n);dialog.dismiss()
        }
        field.setOnEditorActionListener{_,_,_->commit();true}
        card.put(line(button(tr("Отмена", "Cancel")){dialog.dismiss()},button(tr("Готово", "Done"),true){commit()},gap=8),50,gap=16)
        showDialogCard(dialog,card)
        field.requestFocus()
        field.post{getSystemService(InputMethodManager::class.java).showSoftInput(field,InputMethodManager.SHOW_IMPLICIT)}
    }
    private lateinit var stage:FrameLayout
    private lateinit var back:PageBack
    private var previousPage:LinearLayout?=null
    private var connected=false
    private var scanningPage=false
    private fun newPage()=column().apply{
        setBackgroundColor(colors.bg)
        setPadding(dp(16),dp(8),dp(16),dp(12))
    }
    private fun switchPage(){
        back.clear()
        stage.removeAllViews()
        root=newPage()
        stage.addView(root,FrameLayout.LayoutParams(-1,-1))
    }
    private fun previousScreen():View{
        if(inSettings)previousPage?.let{return it}
        return newPage().also{drawHome(it,null)}
    }
    private fun returnPage(){
        if(inSettings)leaveSettings()
        else if(scanningPage || link!=null){
            if(link!=null)rememberAuto(false)
            home()
        }
    }
    private fun showDialogCard(dialog:android.app.Dialog,card:LinearLayout){
        dialogOpen=dialog
        dialog.setOnDismissListener{if(dialogOpen===dialog)dialogOpen=null}
        dialog.setContentView(ScrollView(this).apply{addView(card)})
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.show()
        reveal(card)
        dialog.window?.setLayout(min(dp(408),root.width-dp(32)),WindowManager.LayoutParams.WRAP_CONTENT)
    }
    override fun onConfigurationChanged(c:android.content.res.Configuration){
        super.onConfigurationChanged(c)
        Language.load(this)
        mouseHold.releaseAll();repeatKey.stop()
        storeDraft();hideIme()
        menu?.dismiss();dialogOpen?.dismiss()
        back.clear()
        val settings=inSettings
        if(settings){inSettings=false;previousPage=null;switchPage()}
        applyColors()
        val active=link
        when{
            scanningPage->scan()
            connected && active!=null->pad(active)
            active==null->home()
        }
        if(settings)showSettings()
        stage.requestApplyInsets()
    }
    private fun saveSensitivity(){
        saveControls()
    }

    private fun themedInput()=EditText(this).apply{
        setTextColor(colors.ink)
        setHintTextColor(colors.muted)
        highlightColor=(colors.primary and 0xffffff) or 0x48000000
        if(android.os.Build.VERSION.SDK_INT>=29){
            textCursorDrawable=textCursorDrawable?.mutate()?.apply{setTint(colors.primary)}
            textSelectHandle?.mutate()?.let{it.setTint(colors.primary); setTextSelectHandle(it)}
            textSelectHandleLeft?.mutate()?.let{it.setTint(colors.primary); setTextSelectHandleLeft(it)}
            textSelectHandleRight?.mutate()?.let{it.setTint(colors.primary); setTextSelectHandleRight(it)}
        }
    }
    private fun text(s:String,size:Int=16,c:Int=colors.ink)=TextView(this).apply {
        text=s;textSize=size.toFloat();setTextColor(c);gravity=Gravity.CENTER
        typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    }
    private fun button(title:String,accent:Boolean=false,action:()->Unit)=
        text(title,16,if(accent)colors.onPrimary else colors.ink).apply{
            background=pressable(if(accent)colors.primary else colors.panel,32)
            isFocusable=true
            maxLines=1
            setAutoSizeTextTypeUniformWithConfiguration(10,16,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            setOnClickListener{performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);action()}
        }
    private fun LinearLayout.put(v:View,h:Int=0,weight:Float=0f,gap:Int=8){
        addView(v,LinearLayout.LayoutParams(-1,if(h<0)-2 else dp(h),weight).apply{topMargin=dp(gap)})
    }
    private fun add(v:View,h:Int=0,weight:Float=0f)=root.put(v,h,weight)
    private fun line(vararg vs:View,gap:Int=4)=LinearLayout(this).apply {
        vs.forEachIndexed{i,v->addView(v,LinearLayout.LayoutParams(0,-1,1f).apply{if(i!=0)leftMargin=dp(gap)})}
    }
    private fun column()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
    private fun hideIme(){
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken,0)
        field?.clearFocus()
    }
    override fun onCreate(b:Bundle?){
        super.onCreate(b)
        Language.load(this)
        sensitivity=getPreferences(0).getInt("sensitivity",100).coerceIn(1,200)
        themeChoice=getPreferences(0).getInt("theme",0).coerceIn(0,3)
        val prefs=getPreferences(0)
        tapClick=prefs.getBoolean("tapClick",true)
        reverseScroll=prefs.getBoolean("reverseScroll",false)
        stayAwake=prefs.getBoolean("stayAwake",true)
        reconnect=prefs.getBoolean("reconnect",true)
        showHint=prefs.getBoolean("showHint",true)
        collapse=prefs.getBoolean("collapse",false);idleSeconds=prefs.getInt("idleSeconds",5).coerceIn(2,15)
        floating=prefs.getBoolean("float",false);showLabels=prefs.getBoolean("labels",true)
        holding=prefs.getBoolean("hold",true);holdDelay=prefs.getInt("holdDelay",300).coerceIn(0,800)
        dynamic=prefs.getBoolean("dynamicRoles",true)
        accelerated=prefs.getBoolean("boost",false)
        repeatEnabled=prefs.getBoolean("repeat",true)
        repeatRate=prefs.getInt("rate",12).coerceIn(2,30)
        repeatDelay=prefs.getInt("delay",450).coerceIn(200,1000)/25*25
        recorded=values()
        for(i in revisions.indices)revisions[i]=prefs.getLong("sync$i",1L)
        saved=vault.read("pc")
        draft=vault.read("draft").orEmpty()
        auto=saved!=null && getPreferences(0).getBoolean("auto",true)
        mode=getPreferences(0).getInt("mode",0).coerceIn(0,2)
        stage=FrameLayout(this)
        root=column()
        back=PageBack(this,stage,{root},{previousScreen()},{returnPage()})
        applyColors()
        switchPage()
        if(android.os.Build.VERSION.SDK_INT>=30){
            window.setDecorFitsSystemWindows(false)
            stage.setOnApplyWindowInsetsListener { v,i ->
                val bars=i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom)
                if(connected && !inSettings){
                    val hide=i.isVisible(WindowInsets.Type.ime())
                    root.getChildAt(if(wide)0 else root.childCount-1)?.visibility=if(hide)View.GONE else View.VISIBLE
                }
                i
            }
        }
        setContentView(stage)
        home()
    }
    private fun rememberAuto(value:Boolean){
        auto=value;getPreferences(0).edit().putBoolean("auto",value).apply()
    }
    private fun storeDraft() {
        val value=field?.text?.toString() ?: return
        if(value!=draft){
            draft=value
            if(!vault.save("draft",draft))notice(tr("Не удалось сохранить черновик", "Couldn’t save draft"))
        }
    }
    private fun notice(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    private fun reset(){
        mouseHold.releaseAll();repeatKey.stop()
        back.clear()
        navActivity=null;connected=false;scanningPage=false
        inSettings=false;previousPage=null
        stopCamera();storeDraft();hideIme()
        val previous=link
        link=null;previous?.close()
        pendingText=null
        area=null;field=null;tabs.clear();mask=0
        root.keepScreenOn=false;root.removeAllViews()
    }
    private fun home(message:String?=null){
        reset()
        back.enable(false)
        drawHome(root,message)
    }
    private fun drawHome(page:LinearLayout,message:String?){
        val current=saved
        val title=text("hypremote",29).apply{typeface=brand;gravity=Gravity.CENTER_VERTICAL;letterSpacing=-.043f}
        page.put(header(title.apply{maxLines=1;setAutoSizeTextTypeUniformWithConfiguration(15,29,1,2)}),52,gap=0)
        val hero=FrameLayout(this).apply{
            clipToOutline=false
            addView(Orbit(this@Main,colors,false))
            val art=PointerArt(this@Main,colors,true).apply{enablePause()}
            addView(art,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER).apply{setMargins(dp(42),dp(32),dp(42),dp(32))})
            addView(Orbit(this@Main,colors))
        }
        val controls=column().apply{gravity=Gravity.CENTER_VERTICAL}
        if(wide){
            val body=LinearLayout(this)
            body.addView(hero,LinearLayout.LayoutParams(0,-1,.93f))
            body.addView(ScrollView(this).apply{isFillViewport=true;addView(controls)},LinearLayout.LayoutParams(0,-1,1.07f).apply{leftMargin=dp(18)})
            page.put(body,0,1f,10)
        }else{
            page.put(hero,0,1f,16)
            page.put(controls,-1,gap=14)
        }
        fun caption(s:String,size:Int,color:Int)=text(s,size,color).apply{
            gravity=Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(dp(6),0,dp(6),0)
            if(size>24)letterSpacing=-.036f
            else typeface=Typeface.create("sans-serif",Typeface.NORMAL)
        }
        if(current==null){
            controls.put(caption(if(wide)tr("Подключите ПК", "Connect your PC") else tr("Подключите\nкомпьютер", "Connect your\ncomputer"),if(wide)29 else 39,colors.ink),-1,gap=0)
            controls.put(caption(message?:tr("Откройте hypremote на компьютере. Подключите телефон к той же локальной сети.", "Open hypremote on your computer. Connect your phone to the same local network."),16,if(message==null)colors.muted else colors.danger).apply{
                setLineSpacing(dp(3).toFloat(),1f)
            },-1,gap=10)
        }else{
            val ip=current.split('|')[1]
            controls.put(caption(tr("Ваш компьютер", "Your computer"),if(wide)26 else 32,colors.ink),-1,gap=0)
            val device=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
            val edit=button(ip){pcDialog(current,false)}.apply{
                contentDescription=tr("Изменить IP-адрес $ip", "Edit IP address $ip");tooltipText=tr("Изменить IP-адрес", "Edit IP address")
                gravity=Gravity.START or Gravity.CENTER_VERTICAL
                setAutoSizeTextTypeUniformWithConfiguration(12,19,1,2)
                setPadding(dp(16),0,dp(16),0);compoundDrawablePadding=dp(10)
                setCompoundDrawables(mdIcon("computer",colors.primary),null,mdIcon("edit",colors.muted,18),null)
                background=pressable(colors.surface,24,6)
            }
            device.addView(edit,LinearLayout.LayoutParams(0,-1,1f))
            val remove=iconButton("remove_pc",tr("Забыть компьютер $ip", "Forget computer $ip")){pcDialog(current,true)}.apply{
                background=pressable(colors.track,6,24);setColorFilter(colors.onTrack)
                setPadding(dp(18),dp(14),dp(18),dp(14))
            }
            device.addView(remove,LinearLayout.LayoutParams(dp(62),-1).apply{leftMargin=dp(3)})
            controls.put(device,if(wide)54 else 68,gap=12)
            if(message!=null)controls.put(caption(message,14,colors.danger),-1,gap=8)
            controls.put(button(tr("Подключиться", "Connect"),true){connect(current)}.apply{
                actionIcon("link",colors.onPrimary)
            },if(wide)50 else 64,gap=if(wide)10 else 20)
        }
        controls.put(button(if(current==null)tr("Сканировать QR-код", "Scan QR code") else tr("Новый QR-код", "New QR code"),current==null){
            if(checkSelfPermission(CAMERA)==PackageManager.PERMISSION_GRANTED)scan()
            else requestPermissions(arrayOf(CAMERA),1)
        }.apply{
            if(current!=null){background=pressable(colors.tint,30);setTextColor(colors.onTint)}
            actionIcon("qr_code_scanner",if(current==null)colors.onPrimary else colors.onTint)
        },if(wide)50 else if(current==null)64 else 56,gap=if(current==null)20 else 6)
    }
    private fun pcDialog(current:String,forget:Boolean){
        val dialog=android.app.Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val card=section().apply{setPadding(dp(22),dp(24),dp(22),dp(20))}
        if(forget)card.put(ImageView(this).apply{
            setImageDrawable(symbol("remove_pc",colors.primary))
            scaleType=ImageView.ScaleType.FIT_CENTER
        },36,gap=0)
        card.put(text(if(forget)tr("Забыть компьютер?", "Forget computer?") else tr("Изменить IP-адрес", "Edit IP address"),22).apply{gravity=if(forget)Gravity.CENTER else Gravity.START},-1,gap=if(forget)14 else 0)
        val host=current.split('|')[1]
        card.put(text(if(forget)tr("Адрес $host и ключ подключения будут удалены с телефона. Для повторного подключения понадобится новый QR-код. Черновик сохранится.", "This removes the address $host and pairing key from your phone. You’ll need a new QR code to reconnect. Your draft will be saved.")
            else tr("Введите IPv4 из окна hypremote на компьютере.", "Enter the IPv4 address shown in hypremote on your PC."),15,colors.muted).apply{gravity=Gravity.START;setLineSpacing(dp(2).toFloat(),1f)},-1,gap=12)
        val address=themedInput().apply{
            isSingleLine=true;hint="192.168.1.10"
            contentDescription=tr("IPv4 компьютера", "Computer IPv4 address")
            keyListener=android.text.method.DigitsKeyListener.getInstance("0123456789.")
            filters=arrayOf(android.text.InputFilter.LengthFilter(15))
            setText(host);selectAll();setTextColor(colors.ink);setHintTextColor(colors.muted)
            setPadding(dp(16),0,dp(16),0);background=fieldShape(colors)
            imeOptions=EditorInfo.IME_ACTION_DONE
        }
        val error=text(tr("Проверьте адрес IPv4", "Check the IPv4 address"),14,colors.onPop).apply{visibility=View.GONE}
        if(!forget){card.put(address,58,gap=18);card.put(error,-1)}
        fun submit(){
            if(forget){
                saved=null;vault.save("pc","");rememberAuto(false);dialog.dismiss();home()
            }else{
                val ip=address.text.toString()
                if(!Link.validAddress(ip)){error.visibility=View.VISIBLE;return}
                dialog.dismiss()
                if(link!=null && ip==host)return
                connect(current.split('|').toMutableList().apply{set(1,ip)}.joinToString("|"))
            }
        }
        address.setOnEditorActionListener{_,_,_->submit();true}
        val accept=button(if(forget)tr("Забыть", "Forget") else tr("Подключить", "Connect"),true){submit()}
        val cancel=button(tr("Отмена", "Cancel")){dialog.dismiss()}.apply{
            background=pressable(colors.tint,26);setTextColor(colors.onTint)
        }
        card.put(line(cancel,accept,gap=8),52,gap=20)
        showDialogCard(dialog,card)
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(results.firstOrNull()==0)scan() else home(tr("Для чтения QR-кода разрешите доступ к камере", "Allow camera access to scan the QR code"))
    }
    private fun stopCamera() {
        scanning=false
        camera?.apply { runCatching{setPreviewCallback(null);stopPreview()};release() }
        camera=null
    }
    private fun scan(){
        stopCamera()
        root.removeAllViews();scanning=true
        back.enable(true);scanningPage=true
        reveal(root,42)
        val controls=column().apply{gravity=Gravity.CENTER}
        val title=text(tr("Сканирование QR-кода", "Scan QR code"),if(wide)21 else 26).apply{
            letterSpacing=-.02f;gravity=Gravity.START or Gravity.CENTER_VERTICAL
            leading("qr_code_scanner",colors.primary)
        }
        val frame=FrameLayout(this).apply{
            background=shape(colors.surface,36);clipToOutline=true
        }
        val view=TextureView(this)
        frame.addView(view)
        val guide=ScanGuide(this,colors)
        frame.addView(guide)
        val highlight=CodeHighlight(this,colors)
        frame.addView(highlight)
        if(wide){
            val body=LinearLayout(this)
            body.addView(frame,LinearLayout.LayoutParams(0,-1,1f))
            controls.put(title,-1)
            body.addView(ScrollView(this).apply{isFillViewport=true;addView(controls)},LinearLayout.LayoutParams(0,-1,1f).apply{leftMargin=dp(12)})
            root.put(body,0,1f,0)
        }else{
            add(title,54);add(frame,0,1f);add(controls,-1)
        }
        val hint=text(tr("Наведите камеру на код с экрана ПК", "Point the camera at the code on your PC"),15,colors.muted).apply{
            background=shape(colors.surface,20);setPadding(dp(8),0,dp(8),0)
        }
        controls.put(hint,52)
        var candidate:String?=null
        val confirm=button(tr("Подключиться", "Connect"),true){candidate?.let{connect(it)}}.apply{
            isEnabled=false;alpha=.4f
        }
        val cancel=button(tr("Отмена", "Cancel")){back.goBack()}.apply{background=pressable(colors.track,28);setTextColor(colors.onTrack)}
        controls.put(line(cancel,confirm,gap=8),56)
        view.surfaceTextureListener=object:TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(texture:SurfaceTexture,w:Int,h:Int){
                if(!scanning || !view.isAttachedToWindow)return
                try{
                    val info=Camera.CameraInfo()
                    val id=(0 until Camera.getNumberOfCameras()).firstOrNull{idx->
                        Camera.getCameraInfo(idx,info);info.facing==Camera.CameraInfo.CAMERA_FACING_BACK
                    }?:0
                    Camera.getCameraInfo(id,info)
                    val cam=Camera.open(id);camera=cam
                    val par=cam.parameters
                    val size=par.supportedPreviewSizes.minByOrNull { abs(it.width-1280)+abs(it.height-720) }!!
                    par.setPreviewSize(size.width,size.height)
                    if(par.supportedFocusModes.contains("continuous-picture"))par.focusMode="continuous-picture"
                    cam.parameters=par
                    val degrees=windowManager.defaultDisplay.rotation*90
                    val rotation=if(info.facing==Camera.CameraInfo.CAMERA_FACING_FRONT)
                        (360-(info.orientation+degrees)%360)%360 else (info.orientation-degrees+360)%360
                    cam.setDisplayOrientation(rotation)
                    cam.setPreviewTexture(texture)
                    val swapped=rotation%180!=0
                    val aspect=if(swapped)size.height.toFloat()/size.width else size.width.toFloat()/size.height
                    val ratio=aspect/(w.toFloat()/h)
                    view.setTransform(Matrix().apply{setScale(max(1f,ratio),max(1f,1f/ratio),w/2f,h/2f)})
                    var last=0L
                    var decoding=false
                    val frames=ByteArray(size.width*size.height)
                    val reader=QRCodeReader()
                    cam.setPreviewCallback { data,_ ->
                        val now=android.os.SystemClock.elapsedRealtime()
                        if(now-last>220 && scanning && !decoding && cam===camera && data!=null && data.size>=frames.size){
                            last=now;decoding=true
                            val gray=frames
                            data.copyInto(gray,endIndex=gray.size)
                            thread(isDaemon=true){
                                val cropW=(size.width*(if(swapped)min(1f,ratio) else 1/max(1f,ratio))).toInt().coerceIn(1,size.width)
                                val cropH=(size.height*(if(swapped)1/max(1f,ratio) else min(1f,ratio))).toInt().coerceIn(1,size.height)
                                val source=PlanarYUVLuminanceSource(gray,size.width,size.height,(size.width-cropW)/2,(size.height-cropH)/2,cropW,cropH,false)
                                val result=listOf(source,source.invert()).firstNotNullOfOrNull { image ->
                                    runCatching { reader.decode(BinaryBitmap(HybridBinarizer(image))) }.getOrNull()
                                }
                                runOnUiThread{
                                    decoding=false
                                    if(camera!==cam || !scanning || result==null)return@runOnUiThread
                                    val qr=result.text
                                    val host=Link.readHost(qr)
                                    highlight.mark(result.resultPoints,cropW,cropH,rotation,info.facing==Camera.CameraInfo.CAMERA_FACING_FRONT,host!=null)
                                    if(host==null){
                                        hint.text=if(qr.startsWith("TL1|"))tr("Запустите новый приёмник hypremote", "Start the new hypremote receiver") else tr("Нужен QR-код hypremote", "Scan a hypremote QR code")
                                        return@runOnUiThread
                                    }
                                    guide.visibility=View.GONE
                                    candidate=qr
                                    scanning=false
                                    cam.setPreviewCallback(null)
                                    runCatching { cam.stopPreview() }
                                    title.text=tr("Код распознан", "Code recognized")
                                    hint.text=tr("Подключиться к $host?", "Connect to $host?")
                                    hint.setTextColor(colors.primary)
                                    confirm.isEnabled=true;confirm.alpha=1f
                                    cancel.text=tr("Повторить", "Try again")
                                    cancel.setOnClickListener{scan()}
                                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                }
                            }
                        }
                    }
                    cam.startPreview()
                }catch(e:Exception){root.post{if(view.isAttachedToWindow)home(tr("Не удалось открыть камеру", "Couldn’t open the camera"))}}
            }
            override fun onSurfaceTextureSizeChanged(s:SurfaceTexture,w:Int,h:Int){}
            override fun onSurfaceTextureUpdated(s:SurfaceTexture){}
            override fun onSurfaceTextureDestroyed(s:SurfaceTexture):Boolean=true
        }
    }
    private fun connect(qr:String){
        reset()
        back.enable(true)
        val l=runCatching{Link(qr)}.getOrNull() ?: return home(tr("Неверный код", "Invalid code"))
        link=l
        if(android.os.Build.VERSION.SDK_INT>=29){
            l.controls=snapshot()
            l.received={data->runOnUiThread{receiveSettings(data,l)}}
        }
        reveal(root,42)
        add(FrameLayout(this).apply{addView(Orbit(this@Main,colors,false));addView(PointerArt(this@Main,colors,true),FrameLayout.LayoutParams(-1,-1).apply{setMargins(dp(42),dp(32),dp(42),dp(32))});addView(Orbit(this@Main,colors))},0,1f)
        add(text(tr("Подключение к ", "Connecting to ")+l.host,19),52)
        add(button(tr("Отмена", "Cancel")){rememberAuto(false);home()},54)
        thread(isDaemon=true){
            try{
                l.run(sent={value -> runOnUiThread{
                    if(link===l){
                        pendingText=null
                        if(field?.text?.toString()==value){field?.text?.clear();storeDraft()}
                    }
                }}) { credential ->
                    runOnUiThread {
                        if(link===l){
                            if(saved!=credential && !vault.save("pc",credential))notice(tr("Сопряжение доступно только до закрытия приложения", "Pairing will only last until you close the app"))
                            saved=credential
                            rememberAuto(true)
                            pad(l)
                            reveal(root,42)
                        }
                    }
                }
            }catch(_:Exception){}finally{
                l.close()
                runOnUiThread{if(link===l)home(tr("Нет связи с ", "Couldn’t reach ")+l.host+tr(". Проверьте сеть и запустите приёмник.", ". Check the network and start the receiver."))}
            }
        }
    }
    private fun floatingNav(nav:LinearLayout,heightDp:Int){
        val host=FrameLayout(this)
        host.addView(nav,FrameLayout.LayoutParams(-1,-1))
        root.addView(host,LinearLayout.LayoutParams(min(dp(320),dp(resources.configuration.screenWidthDp-56)),dp(heightDp)).apply{
            gravity=Gravity.CENTER_HORIZONTAL;topMargin=dp(10);bottomMargin=dp(4)
        })
        if(!collapse)return
        var folded=false
        lateinit var mini:ImageButton
        lateinit var timer:Runnable
        fun schedule(){
            host.removeCallbacks(timer)
            if(!folded)host.postDelayed(timer,idleSeconds*1000L)
        }
        mini=iconButton("dialpad",tr("Развернуть панель", "Expand navigation bar")){
            folded=false
            mini.animate().alpha(0f).scaleX(.65f).scaleY(.65f).setDuration(125).withEndAction{mini.visibility=View.INVISIBLE}.start()
            nav.visibility=View.VISIBLE
            nav.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(225).start()
            schedule()
        }.apply{background=pressable(colors.tint,26);visibility=View.INVISIBLE}
        host.addView(mini,FrameLayout.LayoutParams(dp(50),dp(50),Gravity.CENTER))
        timer=Runnable{
            if(!host.isShown || inSettings || folded)return@Runnable
            folded=true
            nav.animate().alpha(0f).scaleX(.16f).scaleY(.8f).setDuration(230).withEndAction{if(folded)nav.visibility=View.INVISIBLE}.start()
            mini.alpha=0f;mini.scaleX=.65f;mini.scaleY=.65f;mini.visibility=View.VISIBLE
            mini.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(230).start()
        }
        navActivity={pressed->if(pressed)host.removeCallbacks(timer) else schedule()}
        host.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener{
            override fun onViewAttachedToWindow(v:View){schedule()}
            override fun onViewDetachedFromWindow(v:View){host.removeCallbacks(timer)}
        })
        schedule()
    }
    private fun pad(l:Link){
        navActivity=null
        connected=true;back.enable(true);mouseHold.releaseAll();repeatKey.stop()
        tabs.clear();mask=0
        root.removeAllViews();root.keepScreenOn=stayAwake
        val status=column()
        status.put(text("hypremote",21).apply{typeface=brand;gravity=Gravity.START or Gravity.CENTER_VERTICAL;letterSpacing=-.043f;maxLines=1;setAutoSizeTextTypeUniformWithConfiguration(11,21,1,2)},28,gap=0)
        val ip=text(l.host,13,colors.primary).apply{
            gravity=Gravity.START or Gravity.CENTER_VERTICAL
            val pen=mdIcon("edit",colors.primary)
            pen.setBounds(0,0,dp(14),dp(14))
            compoundDrawablePadding=dp(6)
            setCompoundDrawables(mdIcon("lock",colors.primary,14),null,pen,null)
        }
        status.addView(ip,LinearLayout.LayoutParams(-2,dp(20)))
        status.contentDescription=tr("Подключено к ${l.host}. Изменить IP-адрес", "Connected to ${l.host}. Edit IP address")
        status.background=pressable(Color.TRANSPARENT,12)
        status.setOnClickListener{saved?.let{pcDialog(it,false)}}
        val top=header(status,true)
        root.put(top,52,gap=0)
        listOf(tr("Тачпад", "Touchpad"),tr("Клавиши", "Keys"),"F1–F12").forEachIndexed{i,label->
            tabs.add(button(label){val delta=i-mode;hideIme();if(delta==0)return@button;mode=i;getPreferences(0).edit().putInt("mode",i).apply();showMode(l);if(delta!=0)area?.let{reveal(it,if(delta>0)28 else -28)}})
        }
        if(wide){
            top.addView(line(*tabs.toTypedArray()),2,LinearLayout.LayoutParams(0,dp(46),1.6f))
        }else tabs.forEachIndexed{i,v->
            v.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);v.textSize=12f
            v.setCompoundDrawables(null,ModeIcon(this,colors,listOf("touchpad_mouse","keyboard","dialpad")[i]),null,null)
            v.contentDescription=v.text;v.tooltipText=v.text
            if(!showLabels){v.text="";v.textSize=0f;v.includeFontPadding=false;v.gravity=Gravity.CENTER;v.setPadding(0,0,0,0)}
            v.compoundDrawablePadding=if(showLabels)dp(3)else 0
        }
        area=FrameLayout(this).also{root.put(it,0,1f,6)}
        val input=themedInput().apply {
            hint=tr("Текст для ПК", "Text for PC");isSingleLine=true;imeOptions=EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            background=fieldShape(colors);setPadding(dp(16),0,dp(10),0)
            setTextColor(colors.ink);setHintTextColor(colors.muted);textSize=16f
            filters=arrayOf(android.text.InputFilter.LengthFilter(256))
            setText(draft);setSelection(length())
        }
        field=input
        fun submit(){
            val s=input.text.toString()
            if(s.isEmpty() || pendingText!=null)return
            if(s.any{it !in ' '..'~' && it !in 'А'..'я' && it !in "Ёё№"}){
                input.error=tr("Поддерживаются русская и английская раскладки", "Russian and English keyboard layouts are supported");return
            }
            storeDraft()
            if(l.send("T $s"))pendingText=s else notice(tr("Повторите отправку", "Try sending again"))
        }
        input.setOnEditorActionListener { _,_,_->submit();true }
        val box=LinearLayout(this)
        box.addView(input,LinearLayout.LayoutParams(0,-1,1f))
        box.addView(iconButton("send",tr("Ввести", "Type")){submit()}.apply{
            setColorFilter(colors.onPrimary)
            background=pressable(colors.primary,18)
        },LinearLayout.LayoutParams(dp(if(wide)56 else 62),-1).apply{leftMargin=dp(6)})
        root.put(box,if(wide)48 else 54,gap=8)
        if(!wide){
            val nav=line(*tabs.toTypedArray(),gap=0)
            val h=if(showLabels)64 else 48
            if(floating){
                nav.background=shape(colors.high,36);nav.elevation=dp(6).toFloat()
                nav.setPadding(dp(5),dp(3),dp(5),dp(3))
                floatingNav(nav,h+6)
            }else root.put(nav,h,gap=6)
        }
        stage.requestApplyInsets()
        showMode(l)
    }
    private fun showMode(l:Link){
        mouseHold.releaseAll();repeatKey.stop()
        val host=area ?: return
        tabs.forEachIndexed{i,v->
            v.isSelected=i==mode
            val active=i==mode
            if(wide){
                v.setTextColor(if(active)colors.onTrack else colors.muted)
                v.background=if(active)pressable(colors.track,24)else pressable(colors.surface,if(i==0)24 else 6,if(i==2)24 else 6)
            }else{
                v.setTextColor(if(active)colors.ink else colors.muted)
                v.background=pressable(Color.TRANSPARENT,28)
                (v.compoundDrawables[1] as ModeIcon).select(active,v.isLaidOut)
            }
        }
        host.removeAllViews()
        val content=column()
        if(mode==0){
            mask=0;touchpad(content,l);host.addView(content)
        }else{
            val scroll=ScrollView(this).apply{isFillViewport=true;isVerticalScrollBarEnabled=true;addView(content)}
            host.addView(scroll)
            keyboard(content,l)
        }

    }
    private fun touchpad(box:LinearLayout,l:Link){
        val surface=FrameLayout(this).apply{
            background=shape(colors.surface,36).apply{setStroke(dp(1),this@Main.colors.outline)};clipToOutline=true
            contentDescription=tr("Тачпад", "Touchpad")
        }
        surface.addView(PadGrid(this,colors))
        val dots=PadSurface(this,colors)
        surface.addView(dots)
        val art=PointerArt(this,colors,false)
        surface.addView(art,FrameLayout.LayoutParams(dp(112),dp(112),Gravity.CENTER))
        val hint=text(if(tapClick)tr("Касание для клика · Прокрутка двумя пальцами", "Tap to click · Scroll with two fingers") else tr("Прокрутка двумя пальцами", "Scroll with two fingers"),12,colors.muted).apply{
            background=shape(colors.low,14)
            setPadding(dp(6),0,dp(6),0)
            maxLines=1
            setAutoSizeTextTypeUniformWithConfiguration(9,13,1,android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        surface.addView(hint,FrameLayout.LayoutParams(-1,dp(32),Gravity.BOTTOM).apply{
            bottomMargin=dp(12);leftMargin=dp(14);rightMargin=dp(14)
        })
        surface.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_->
            art.visibility=if(surface.height>dp(188))View.VISIBLE else View.GONE
            hint.visibility=if(showHint && surface.height>dp(96))View.VISIBLE else View.GONE
        }
        val density=resources.displayMetrics.density
        val indicator=PointF()
        val motion=PointerMotion(density){dx,dy->l.move(dx,dy)}
        var multi=false
        var scrollY=0f
        surface.setOnTouchListener { view,e ->
            val two=e.pointerCount>=2
            val cy=if(two)(e.y+e.getY(1))/2 else e.y
            dots.point=if(e.actionMasked==MotionEvent.ACTION_UP || e.actionMasked==MotionEvent.ACTION_CANCEL)null else indicator.apply{set(e.x,e.y)}
            when(e.actionMasked){
                MotionEvent.ACTION_DOWN->{
                    view.requestUnbufferedDispatch(e)
                    motion.begin(e.x,e.y,sensitivity,accelerated,e.eventTime)
                    multi=false
                    art.animate().scaleX(.82f).scaleY(.82f).setDuration(120).start()
                }
                MotionEvent.ACTION_POINTER_DOWN->{multi=true;scrollY=cy}
                MotionEvent.ACTION_POINTER_UP->{
                    if(e.pointerCount==3){
                        val first=if(e.actionIndex==0)1 else 0
                        val second=if(e.actionIndex==2)1 else 2
                        scrollY=(e.getY(first)+e.getY(second))/2
                    }
                }
                MotionEvent.ACTION_MOVE->{
                    if(two){
                        val dy=((cy-scrollY)*1.8f/density).roundToInt()
                        if(abs(dy)>=4){l.send("S ${if(reverseScroll)dy/2 else -dy/2}");scrollY=cy}
                    } else if(!multi) motion.sample(e.x,e.y,e.eventTime)
                }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{
                    art.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
                    if(e.actionMasked==MotionEvent.ACTION_UP && !multi){
                        motion.sample(e.x,e.y,e.eventTime)
                        if(tapClick && !motion.moved)l.send("L")
                    }
                }
            }
            true
        }
        val controls=if(wide)column()else box
        if(wide){
            val side=LinearLayout(this)
            side.addView(surface,LinearLayout.LayoutParams(0,-1,1f))
            side.addView(controls,LinearLayout.LayoutParams(dp(166),-1).apply{leftMargin=dp(8)})
            box.put(side,0,1f,0)
        }else box.put(surface,0,1f,0)
        fun mouse(label:String,key:String)=button(label){l.send(key)}.apply{
            background=pressable(colors.tint,if(key=="L")28 else 6,if(key=="R")28 else 6)
            if(!wide)actionIcon(if(key=="L")"left_click" else "right_click",colors.onTint)
            setTextColor(colors.onTint)
            contentDescription=if(key=="L")tr("Левая кнопка мыши", "Left mouse button") else tr("Правая кнопка мыши", "Right mouse button")
            if(holding && l.canHold)mouseHold.bind(this,key,l,holdDelay)
        }
        val clicks=line(mouse(tr("ЛКМ", "LMB"),"L"),mouse(tr("ПКМ", "RMB"),"R"))
        controls.put(clicks,if(wide)0 else 52,if(wide)1f else 0f,if(wide)0 else 5)
        fun quick(label:String,key:String)=button(label){l.send("K 0 $key")}.apply{
            val hot=key=="enter"
            background=pressable(colors.surface,if(key=="esc")24 else 6,if(hot)24 else 6)
            setTextColor(colors.ink)
            if(key=="back")repeatKey.bind(this,repeatEnabled,repeatDelay,1000/repeatRate){l.send("K 0 back")}
        }
        if(wide){
            controls.put(line(quick("Esc","esc"),quick("Tab","tab")),0,1f,5)
            controls.put(line(quick("⌫","back"),quick("Enter","enter")),0,1f,5)
        }else controls.put(line(quick("Esc","esc"),quick("Tab","tab"),quick("⌫","back"),quick("Enter","enter")),48,gap=5)
    }
    private fun keyboard(box:LinearLayout,l:Link){
        val toggles=mutableMapOf<Int,TextView>()
        val info=text("",13,colors.muted)
        fun update(){
            toggles.forEach{(n,v)->
                val active=mask and n !=0
                v.isSelected=active
                v.setTextColor(if(active)colors.onPrimary else colors.onTrack)
                v.background=if(active)pressable(colors.primary,24)else pressable(colors.track,if(n==4)24 else 6,if(n==64)24 else 6)
            }
            val names=toggles.filterKeys{it and mask!=0}.values.joinToString(" + "){it.text}
            info.text=if(mask==0)tr("Выберите сочетание или нажмите клавишу", "Choose a shortcut or press a key") else "$names + …"
        }
        fun press(key:String){
            if(l.send("K $mask $key")){mask=0;update()}else notice(tr("Повторите нажатие", "Try pressing again"))
        }
        for((name,n) in listOf("Ctrl" to 4,"Alt" to 8,"Shift" to 1,"Super" to 64)){
            toggles[n]=button(name){mask=mask xor n;update()}.apply{
                setOnLongClickListener {mask=mask and n.inv();press(name.lowercase());true}
            }
        }
        update()
        val left=if(wide)column()else box
        val right=if(wide)column()else box
        if(wide){
            val halves=LinearLayout(this)
            halves.addView(left,LinearLayout.LayoutParams(0,-1,2.65f))
            halves.addView(right,LinearLayout.LayoutParams(0,-1,1f).apply{leftMargin=dp(8)})
            box.put(halves,190,1f,0)
        }else{
            box.put(line(*toggles.values.toTypedArray()),48,gap=0)
            box.put(info,28,gap=2)
        }
        fun keys(labels:String,pink:Boolean=false,dest:LinearLayout=left){
            val names=labels.split(" ")
            val vs=names.mapIndexed { pos,label->
                toggles.values.firstOrNull{it.text==label}?.let{return@mapIndexed it}
                val id=when(label){"↑"->"up";"↓"->"down";"←"->"left";"→"->"right";"⌫"->"back";tr("Пробел", "Space")->"space";"PrtSc"->"print";else->label.lowercase()}
                button(label){press(id)}.apply{
                    if(id=="back")repeatKey.bind(this,repeatEnabled,repeatDelay,1000/repeatRate){press("back")}
                    val hot=pink || label=="Enter"
                    val fill=if(hot)colors.pop else if(label.length>1)colors.high else colors.surface
                    background=pressable(fill,if(pos==0)19 else 6,if(pos==names.lastIndex)19 else 6)
                    setTextColor(if(hot)colors.onPop else colors.ink)
                }
            }
            val row=line(*vs.toTypedArray(),gap=3)
            vs.forEachIndexed{i,v->if(names[i]==tr("Пробел", "Space"))(v.layoutParams as LinearLayout.LayoutParams).weight=2.7f}
            dest.put(row,if(wide)0 else 48,1f,if(wide && dest.childCount==0)0 else 4)
        }
        if(wide){
            if(mode==1){
                keys("1 2 3 4 5 6 7 8 9 0")
                keys("Q W E R T Y U I O P")
                keys("A S D F G H J K L")
                keys("Z X C V B N M")
                keys(tr("- = Пробел , . /", "- = Space , . /"))
            }else{
                keys("F1 F2 F3 F4 F5 F6",true)
                keys("F7 F8 F9 F10 F11 F12",true)
                keys("Home End PgUp PgDn")
                keys("Ins Del PrtSc Pause Menu")
                keys("[ ] ; ' \\")
            }
            keys("Ctrl Alt Shift",dest=right)
            keys("Super Esc Tab",dest=right)
            keys("Del ⌫ Enter",dest=right)
            keys("Home ↑ End",true,right)
            keys("← ↓ →",true,right)
        }else if(mode==1){
            keys("Esc Tab ⌫ Del Enter")
            keys("1 2 3 4 5 6 7 8 9 0")
            keys("Q W E R T Y U I O P")
            keys("A S D F G H J K L")
            keys("Z X C V B N M")
            keys(tr("- = Пробел , . /", "- = Space , . /"))
            keys("← ↑ ↓ →",true)
        }else{
            for(i in 0..2)keys((1..4).joinToString(" "){"F"+(it+i*4)},true)
            keys("Home End PgUp PgDn")
            keys("Ins Del PrtSc Pause")
            keys("Esc Tab Menu Enter")
            keys("[ ] ; ' \\")
            keys("← ↑ ↓ →")
        }
    }
    override fun onStart(){
        super.onStart()
        if(auto && reconnect && link==null && !scanning && !inSettings)saved?.let{connect(it)}
    }
    override fun onPause(){mouseHold.releaseAll();repeatKey.stop();saveSensitivity();storeDraft();super.onPause()}
    override fun onStop(){
        if(camera!=null || link!=null || scanning)home()
        super.onStop()
    }
    override fun onWindowFocusChanged(focus:Boolean){
        super.onWindowFocusChanged(focus)
        if(!focus){mouseHold.releaseAll();repeatKey.stop()}
    }
    override fun onBackPressed(){
        if(inSettings || scanningPage || link!=null)back.goBack() else super.onBackPressed()
    }
    override fun onDestroy(){
        mouseHold.releaseAll();repeatKey.stop();back.enable(false)
        menu?.dismiss();dialogOpen?.dismiss()
        super.onDestroy()
    }
}
