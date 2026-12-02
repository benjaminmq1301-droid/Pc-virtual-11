package dev.virtualpc11

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/** Minimal RFB 3.8 viewer: raw framebuffer updates and basic pointer/keyboard input. */
class VncView(context: Context, private val onStatus: (String) -> Unit) : View(context) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    @Volatile private var pixels = IntArray(0)
    @Volatile private var fbWidth = 0
    @Volatile private var fbHeight = 0
    private val active = AtomicBoolean(false)
    @Volatile private var output: DataOutputStream? = null
    private var lastX = 0
    private var lastY = 0

    fun connect() {
        if (!active.compareAndSet(false, true)) return
        Thread({
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", 5900), 4000)
                    socket.tcpNoDelay = true
                    val input = DataInputStream(socket.getInputStream())
                    val out = DataOutputStream(socket.getOutputStream()); output = out
                    val version = ByteArray(12); input.readFully(version)
                    out.write("RFB 003.008\n".toByteArray(Charsets.US_ASCII)); out.flush()
                    val securityCount = input.readUnsignedByte()
                    require(securityCount > 0) { "QEMU VNC recusou a conexão." }
                    val methods = ByteArray(securityCount); input.readFully(methods)
                    require(methods.any { it.toInt() == 1 }) { "Este viewer só aceita VNC sem senha, restrito ao loopback local." }
                    out.writeByte(1); out.flush()
                    require(input.readInt() == 0) { "Falha de segurança no handshake VNC." }
                    out.writeByte(1); out.flush() // shared connection
                    fbWidth = input.readUnsignedShort(); fbHeight = input.readUnsignedShort()
                    require(fbWidth in 1..8192 && fbHeight in 1..8192) { "Resolução VNC inválida." }
                    val nameLen = input.readInt(); require(nameLen in 0..65536)
                    val name = ByteArray(nameLen); input.readFully(name)
                    pixels = IntArray(fbWidth * fbHeight) { Color.BLACK }
                    // 32bpp, 24-bit true color, little-endian, RGB shifts 16/8/0.
                    out.writeByte(0); out.writeByte(0); out.writeShort(0)
                    out.writeByte(32); out.writeByte(24); out.writeByte(0); out.writeByte(1)
                    out.writeShort(255); out.writeShort(255); out.writeShort(255)
                    out.writeByte(16); out.writeByte(8); out.writeByte(0); out.write(byteArrayOf(0,0,0)); out.flush()
                    out.writeByte(2); out.writeByte(1); out.writeShort(1); out.writeInt(0); out.flush() // raw encoding
                    requestUpdate(out, false)
                    onStatus("Conectado ao framebuffer VNC (${fbWidth}×${fbHeight}).")
                    while (active.get()) {
                        when (input.readUnsignedByte()) {
                            0 -> {
                                input.readUnsignedByte()
                                val rects = input.readUnsignedShort()
                                repeat(rects) {
                                    val x=input.readUnsignedShort(); val y=input.readUnsignedShort()
                                    val w=input.readUnsignedShort(); val h=input.readUnsignedShort()
                                    val encoding=input.readInt()
                                    require(encoding == 0) { "Codificação VNC não suportada: $encoding (esperado raw)." }
                                    require(x+w<=fbWidth && y+h<=fbHeight && w.toLong()*h<=16_777_216) { "Retângulo VNC inválido." }
                                    val row = ByteArray(w*4)
                                    val data = pixels
                                    repeat(h) { dy ->
                                        input.readFully(row)
                                        val bb=ByteBuffer.wrap(row).order(ByteOrder.LITTLE_ENDIAN)
                                        for (dx in 0 until w) {
                                            val c=bb.int
                                            data[(y+dy)*fbWidth+x+dx]=Color.rgb((c shr 16) and 255,(c shr 8) and 255,c and 255)
                                        }
                                    }
                                }
                                postInvalidate()
                                requestUpdate(out, true)
                            }
                            2 -> { /* bell */ }
                            3 -> { val n=input.readInt(); require(n in 0..1_000_000); input.skipBytes(n) }
                            else -> throw IllegalStateException("Mensagem RFB desconhecida.")
                        }
                    }
                }
            } catch (e: Exception) {
                if (active.get()) onStatus("Tela da VM indisponível: ${e.message ?: e.javaClass.simpleName}")
            } finally { output=null; active.set(false) }
        }, "vnc-client").apply { isDaemon=true; start() }
    }

    private fun requestUpdate(out: DataOutputStream, incremental: Boolean) {
        synchronized(out) { out.writeByte(3); out.writeByte(if (incremental) 1 else 0); out.writeShort(0); out.writeShort(0); out.writeShort(fbWidth); out.writeShort(fbHeight); out.flush() }
    }

    fun disconnect() { active.set(false); try { output?.close() } catch (_: Exception) {} }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(15, 23, 42))
        val data=pixels
        if (data.isEmpty()) {
            paint.color=Color.WHITE; paint.textSize=18f
            canvas.drawText("Aguardando framebuffer real do QEMU…", 24f, height/2f, paint)
            return
        }
        val bitmap=android.graphics.Bitmap.createBitmap(data, fbWidth, fbHeight, android.graphics.Bitmap.Config.ARGB_8888)
        canvas.drawBitmap(bitmap, null, android.graphics.Rect(0,0,width,height), paint)
        bitmap.recycle()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x=(event.x/width.coerceAtLeast(1)*fbWidth).toInt().coerceIn(0,(fbWidth-1).coerceAtLeast(0))
        val y=(event.y/height.coerceAtLeast(1)*fbHeight).toInt().coerceIn(0,(fbHeight-1).coerceAtLeast(0))
        lastX=x; lastY=y
        val button=if (event.action==MotionEvent.ACTION_UP) 0 else 1
        sendPointer(button,x,y); return true
    }
    private fun sendPointer(button:Int,x:Int,y:Int) { try { output?.let { synchronized(it) { it.writeByte(5); it.writeByte(button); it.writeShort(x); it.writeShort(y); it.flush() } } } catch (_:Exception) {} }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean = sendKey(keyCode, true) || super.onKeyDown(keyCode,event)
    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean = sendKey(keyCode, false) || super.onKeyUp(keyCode,event)
    private fun sendKey(keyCode:Int, down:Boolean):Boolean {
        val key=when {
            keyCode in android.view.KeyEvent.KEYCODE_A..android.view.KeyEvent.KEYCODE_Z -> 'a'.code+(keyCode-android.view.KeyEvent.KEYCODE_A)
            keyCode in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 -> '0'.code+(keyCode-android.view.KeyEvent.KEYCODE_0)
            keyCode==android.view.KeyEvent.KEYCODE_ENTER -> 0xff0d
            keyCode==android.view.KeyEvent.KEYCODE_DEL -> 0xff08
            keyCode==android.view.KeyEvent.KEYCODE_TAB -> 0xff09
            keyCode==android.view.KeyEvent.KEYCODE_SPACE -> 0x20
            keyCode==android.view.KeyEvent.KEYCODE_DPAD_LEFT -> 0xff51
            keyCode==android.view.KeyEvent.KEYCODE_DPAD_UP -> 0xff52
            keyCode==android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> 0xff53
            keyCode==android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 0xff54
            else -> return false
        }
        try { output?.let { synchronized(it) { it.writeByte(4); it.writeByte(if(down)1 else 0); it.writeShort(0); it.writeInt(key); it.flush() } } } catch (_:Exception) {}
        return true
    }
}
