@file:Suppress("DEPRECATION")
package dev.touchlink.pad

import android.app.*
import android.content.*
import android.content.pm.*
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import java.io.*
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

/** Stable releases only. The Android signing certificate is the trust anchor. */
object Updates {
    const val ASSET="hypremote.apk"
    fun valid(repo:String)=UpdatePolicy.valid(repo)
    data class Release(val version:String,val url:String,val size:Int,val sha:String)
    class Problem(message:String):IOException(message)
    private fun version(s:String)=UpdatePolicy.version(s) ?: throw Problem(tr("Ожидалась версия вида v1.2.3", "Expected a version like v1.2.3"))
    fun latest(repo:String,installed:String,json:String):Release? {
        require(valid(repo))
        val data=JSONObject(json)
        if(data.getBoolean("draft") || data.getBoolean("prerelease"))return null
        val tag=data.getString("tag_name")
        if(version(tag)<=version(installed))return null
        val list=data.getJSONArray("assets")
        for(i in 0 until list.length()){
            val item=list.getJSONObject(i)
            if(item.getString("name")!=ASSET)continue
            val size=item.getLong("size")
            val digest=item.optString("digest","")
            if(!UpdatePolicy.validAsset(size,digest))throw Problem(tr("Неверный размер APK или отсутствует SHA-256", "Invalid APK size or missing SHA-256"))
            return Release(tag,"https://github.com/$repo/releases/download/$tag/$ASSET",size.toInt(),digest.substringAfter(':'))
        }
        throw Problem(tr("В релизе нет файла $ASSET", "Release is missing $ASSET"))
    }
    private fun fetch(url:String,limit:Int,out:OutputStream){
        var target=URL(url)
        val start=android.os.SystemClock.elapsedRealtime()
        repeat(5){
            if(target.protocol!="https" || target.userInfo!=null || target.port !in listOf(-1,443) ||
                target.host !in setOf("api.github.com","github.com","release-assets.githubusercontent.com","objects.githubusercontent.com"))
                throw Problem(tr("Неизвестный адрес загрузки", "Unrecognized download address"))
            val c=target.openConnection() as HttpsURLConnection
            try{
                c.instanceFollowRedirects=false
                c.connectTimeout=10000;c.readTimeout=15000
                c.setRequestProperty("User-Agent","hypremote-android")
                when(c.responseCode){
                    301,302,303,307,308->{target=URL(target,c.getHeaderField("Location"));return@repeat}
                    404->throw Problem(tr("Репозиторий или стабильный релиз не найден", "Repository or stable release not found"))
                    403,429->throw Problem(tr("GitHub ограничил запросы. Повторите позже", "GitHub rate limit reached. Try again later"))
                    200->Unit
                    else->throw Problem(tr("Ошибка GitHub · HTTP ${c.responseCode}", "GitHub error · HTTP ${c.responseCode}"))
                }
                c.inputStream.use{input->
                    var total=0
                    val buffer=ByteArray(32768)
                    while(true){
                        val n=input.read(buffer)
                        if(n<0)break
                        total+=n
                        if(total>limit)throw Problem(tr("Размер загрузки превышен", "Download size limit exceeded"))
                        if(android.os.SystemClock.elapsedRealtime()-start>120000)throw Problem(tr("Время загрузки истекло", "Download timed out"))
                        out.write(buffer,0,n)
                    }
                }
                return
            }finally{c.disconnect()}
        }
        throw Problem(tr("Слишком много перенаправлений", "Too many redirects"))
    }
    fun check(repo:String,installed:String):Release? {
        require(valid(repo))
        val data=ByteArrayOutputStream()
        fetch("https://api.github.com/repos/$repo/releases/latest",1024*1024,data)
        return latest(repo,installed,data.toString("UTF-8"))
    }
    private fun code(info:PackageInfo)=if(Build.VERSION.SDK_INT>=28)info.longVersionCode else info.versionCode.toLong()
    private fun signatures(info:PackageInfo)=if(Build.VERSION.SDK_INT>=28)
        info.signingInfo?.apkContentsSigners?.toSet().orEmpty() else info.signatures?.toSet().orEmpty()
    fun verify(context:Context,file:File,release:Release){
        val digest=MessageDigest.getInstance("SHA-256")
        file.inputStream().use{input->
            val buffer=ByteArray(32768)
            while(true){
                val read=input.read(buffer)
                if(read<0)break
                digest.update(buffer,0,read)
            }
        }
        if(file.length()!=release.size.toLong() || digest.digest().joinToString(""){"%02x".format(it)}!=release.sha)
            throw Problem(tr("Контрольная сумма APK не совпала", "APK checksum mismatch"))
        val pm=context.packageManager
        val flags=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val old=pm.getPackageInfo(context.packageName,flags)
        val new=pm.getPackageArchiveInfo(file.absolutePath,flags) ?: throw Problem(tr("Не удалось проверить APK", "Couldn’t verify the APK"))
        if(new.packageName!=old.packageName || code(new)<=code(old) || new.versionName!=release.version.removePrefix("v"))
            throw Problem(tr("Пакет или версия обновления не подходят", "Incompatible package or update version"))
        if(!UpdatePolicy.sameSigner(signatures(old),signatures(new)))
            throw Problem(tr("Подпись APK отличается от установленного приложения", "The APK signature differs from the installed app’s signature"))
    }
    fun download(context:Context,release:Release):File {
        val file=File.createTempFile("update-", ".apk",context.cacheDir)
        try{
            file.outputStream().use{fetch(release.url,release.size,it)}
            verify(context,file,release)
            return file
        }catch(e:Exception){file.delete();throw e}
    }
    fun install(context:Context,file:File){
        val installer=context.packageManager.packageInstaller
        val params=PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(file.length())
        val id=installer.createSession(params)
        try{
            installer.openSession(id).use{session->
                session.openWrite("base.apk",0,file.length()).use{out->
                    file.inputStream().use{it.copyTo(out)}
                    session.fsync(out)
                }
                val result=Intent(context,InstallResult::class.java)
                val flags=if(Build.VERSION.SDK_INT>=31)PendingIntent.FLAG_MUTABLE else 0
                session.commit(PendingIntent.getBroadcast(context,id,result,flags).intentSender)
            }
        }catch(e:Exception){installer.abandonSession(id);throw e}
    }
    fun permission(context:Context)=Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+context.packageName))
}

class InstallResult:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        Language.load(context)
        when(intent.getIntExtra(PackageInstaller.EXTRA_STATUS,-2)){
            PackageInstaller.STATUS_PENDING_USER_ACTION->{
                val prompt=intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                try{context.startActivity(prompt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
                catch(_:Exception){Toast.makeText(context,tr("Откройте приложение и повторите установку", "Open the app and try installing again"),Toast.LENGTH_LONG).show()}
            }
            PackageInstaller.STATUS_SUCCESS->Unit
            PackageInstaller.STATUS_FAILURE_ABORTED->Unit
            else->Toast.makeText(context,tr("Android не установил обновление", "Android didn’t install the update"),Toast.LENGTH_LONG).show()
        }
    }
}
