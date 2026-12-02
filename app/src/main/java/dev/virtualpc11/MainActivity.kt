package dev.virtualpc11

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var store: VmStore
    private lateinit var root: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var log: TextView
    private var selectedIsoFor: String? = null
    private var vnc: VncView? = null
    private val worker=Executors.newSingleThreadExecutor()
    private val controller by lazy { QemuController(this) { message -> runOnUiThread { appendLog(message) } } }
    private val blue=Color.rgb(0,103,192)

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        store=VmStore(this)
        showManager()
    }
    private fun base(): LinearLayout = LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL; setPadding(22,18,22,18); setBackgroundColor(Color.rgb(245,247,250))
    }
    private fun text(value:String,size:Float=16f,bold:Boolean=false)=TextView(this).apply {
        text=value; textSize=size; setTextColor(Color.rgb(30,41,59)); if(bold) setTypeface(null,android.graphics.Typeface.BOLD)
    }
    private fun button(label:String, action:()->Unit)=Button(this).apply { text=label; setOnClickListener { action() } }
    private fun showManager() {
        vnc?.disconnect(); vnc=null
        root=base(); root.addView(text("Virtual PC 11",28f,true)); root.addView(text("Gerenciador de máquinas virtuais • emulação x86_64 por software",14f))
        root.addView(text("Aviso: não há aceleração de GPU ou CPU x86 nativa. Firmware UEFI/TPM e o executável QEMU precisam ser fornecidos separadamente.",13f))
        root.addView(button("＋  Criar máquina virtual") { createDialog() })
        val scroll=ScrollView(this); list=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }; scroll.addView(list)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        log=TextView(this).apply { textSize=12f; setTextColor(Color.DKGRAY); text="Diagnóstico: aguardando ação."; maxLines=4 }
        root.addView(log); setContentView(root); refreshList()
    }
    private fun refreshList() {
        list.removeAllViews()
        store.list().forEach { vm ->
            val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(14,10,14,10); setBackgroundColor(Color.WHITE) }
            card.addView(text(vm.name,19f,true)); card.addView(text("RAM ${vm.memoryMiB} MiB • disco ${vm.diskGiB} GiB (arquivo persistente privado)"))
            val row=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
            row.addView(button("Iniciar") { startVm(vm) },LinearLayout.LayoutParams(0,-2,1f))
            row.addView(button("ISO") { chooseIso(vm) },LinearLayout.LayoutParams(0,-2,1f))
            row.addView(button("Excluir") { confirmDelete(vm) },LinearLayout.LayoutParams(0,-2,1f))
            card.addView(row); list.addView(card,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=12 })
        }
        if(store.list().isEmpty()) list.addView(text("Nenhuma VM criada. Crie uma máquina para provisionar seu disco virtual persistente.",16f))
    }
    private fun createDialog() {
        val form=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(20,8,20,0) }
        val name=EditText(this).apply { hint="Nome da máquina"; setSingleLine() }
        val ram=EditText(this).apply { hint="RAM em MiB (ex.: 4096)"; inputType=2; setText("4096") }
        val disk=EditText(this).apply { hint="Disco em GiB (ex.: 64)"; inputType=2; setText("64") }
        form.addView(name); form.addView(ram); form.addView(disk)
        AlertDialog.Builder(this).setTitle("Nova máquina virtual").setView(form)
            .setNegativeButton("Cancelar",null).setPositiveButton("Criar",null).create().also { dialog ->
                dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    try { store.create(name.text.toString(),ram.text.toString().toInt(),disk.text.toString().toInt()); dialog.dismiss(); refreshList(); appendLog("VM criada no armazenamento privado do aplicativo.") }
                    catch(e:Exception) { appendLog("Erro: ${e.message}"); Toast.makeText(this,e.message,Toast.LENGTH_LONG).show() }
                } }; dialog.show()
            }
    }
    private fun chooseIso(vm:VmConfig) {
        selectedIsoFor=vm.id
        val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="application/octet-stream"; addCategory(Intent.CATEGORY_OPENABLE) }
        @Suppress("DEPRECATION") startActivityForResult(intent,100)
    }
    @Deprecated("Legacy callback kept for compatibility with the minSdk")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode!=100||resultCode!=RESULT_OK) return
        val vm=store.list().firstOrNull { it.id==selectedIsoFor }?:return
        val uri=data?.data?:return
        worker.execute {
            try {
                val dest=File(store.vmDirectory(vm),"installer.iso")
                contentResolver.openInputStream(uri)!!.use { input->dest.outputStream().use { input.copyTo(it) } }
                val updated=vm.copy(isoPath=dest.absolutePath)
                // VmStore currently updates metadata by replacing the entry via a dedicated method.
                store.setIso(updated)
                runOnUiThread { appendLog("ISO copiada para o espaço privado: ${dest.length()} bytes."); refreshList() }
            } catch(e:Exception) { runOnUiThread { appendLog("Falha ao importar ISO: ${e.message}") } }
        }
    }
    private fun startVm(vm:VmConfig) {
        worker.execute {
            try {
                controller.start(vm)
                runOnUiThread {
                    root=base(); root.addView(text(vm.name,20f,true)); root.addView(button("Desligar VM") { controller.stop(); showManager() })
                    vnc=VncView(this) { msg->runOnUiThread { appendLog(msg) } }.apply { isFocusable=true; isFocusableInTouchMode=true }
                    root.addView(vnc,LinearLayout.LayoutParams(-1,0,1f)); setContentView(root); vnc?.requestFocus(); vnc?.connect()
                    appendLog("Processo QEMU iniciado; aguardando imagem framebuffer real (tela não é simulada).")
                }
            } catch(e:Exception) { runOnUiThread { appendLog("Falha ao iniciar: ${e.message}"); AlertDialog.Builder(this).setTitle("Não foi possível iniciar").setMessage(e.message).setPositiveButton("OK",null).show() } }
        }
    }
    private fun confirmDelete(vm:VmConfig) = AlertDialog.Builder(this).setTitle("Excluir ${vm.name}?")
        .setMessage("O disco virtual e todos os dados locais desta máquina serão apagados.")
        .setNegativeButton("Cancelar",null).setPositiveButton("Excluir") { _,_-> if(controller.isRunning) appendLog("Pare a VM antes de excluir.") else { store.delete(vm); refreshList() } }.show()
    private fun appendLog(message:String) { if(::log.isInitialized) log.text="$message\n${log.text}" }
    override fun onDestroy() { vnc?.disconnect(); worker.shutdownNow(); super.onDestroy() }
}
