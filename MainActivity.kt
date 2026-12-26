package com.semo.camera

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var shutter: Button
    private lateinit var liveButton: Button
    private lateinit var flashButton: Button
    private lateinit var timerButton: Button
    private lateinit var cameraExecutor: ExecutorService
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var camera: Camera? = null
    private var recording: Recording? = null
    private var lens = CameraSelector.LENS_FACING_BACK
    private var flashOn = false
    private var timerSeconds = 0
    private var nightMode = false
    private var liveMode = true

    private val permissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.CAMERA] == true) startCamera()
        else toast("لازم تسمح باستخدام الكاميرا")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        cameraExecutor = Executors.newSingleThreadExecutor()
        buildInterface()
        if (hasPermissions()) startCamera()
        else permissions.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    private fun hasPermissions() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun buildInterface() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        root.addView(previewView, FrameLayout.LayoutParams(-1, -1))

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(18, 18, 18, 12)
            setBackgroundColor(0x55000000)
        }
        val brand = TextView(this).apply {
            text = "SEMO CAMERA"
            textSize = 17f
            setTextColor(Color.WHITE)
            letterSpacing = .14f
        }
        top.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        flashButton = makeButton("⚡ OFF") { toggleFlash() }
        top.addView(flashButton)
        val night = makeButton("☾") { nightMode = !nightMode; toast(if (nightMode) "الوضع الليلي: تجريبي" else "تم إيقاف الوضع الليلي") }
        top.addView(night)
        root.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(14, 14, 14, 24)
            setBackgroundColor(0x99000000.toInt())
        }
        status = TextView(this).apply {
            text = "PHOTO  •  LIVE PHOTO"
            setTextColor(Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            letterSpacing = .12f
        }
        bottom.addView(status)
        val modes = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, 10, 0, 10) }
        timerButton = makeButton("⏱ OFF") { cycleTimer() }
        modes.addView(timerButton)
        liveButton = makeButton("LIVE ●") { liveMode = !liveMode; liveButton.text = if (liveMode) "LIVE ●" else "LIVE OFF"; updateStatus() }
        modes.addView(liveButton)
        val video = makeButton("VIDEO") { toast("تصوير الفيديو المستقل قيد الإضافة؛ Live Photo يحفظ مقطع الحركة") }
        modes.addView(video)
        bottom.addView(modes)

        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
        }
        val gallery = makeButton("STUDIO") { openStudio() }
        controls.addView(gallery, LinearLayout.LayoutParams(0, 58, 1f))
        shutter = Button(this).apply {
            text = "●"
            textSize = 35f
            setTextColor(Color.BLACK)
            background = roundedWhite()
            contentDescription = "التقاط صورة"
        }
        val shutterParams = LinearLayout.LayoutParams(86, 86).apply { setMargins(18, 0, 18, 0) }
        controls.addView(shutter, shutterParams)
        shutter.setOnClickListener { capturePhoto() }
        val switch = makeButton("↻") { switchCamera() }
        controls.addView(switch, LinearLayout.LayoutParams(0, 58, 1f))
        bottom.addView(controls)
        val zoom = SeekBar(this).apply {
            max = 100
            progress = 0
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, p: Int, user: Boolean) {
                    if (user) camera?.cameraControl?.setLinearZoom(p / 100f)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        bottom.addView(zoom)
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
    }

    private fun makeButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 12f
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.TRANSPARENT)
        setOnClickListener { action() }
        isAllCaps = false
    }

    private fun roundedWhite(): android.graphics.drawable.Drawable {
        val d = android.graphics.drawable.GradientDrawable()
        d.shape = android.graphics.drawable.GradientDrawable.OVAL
        d.setColor(Color.WHITE)
        d.setStroke(5, Color.LTGRAY)
        return d
    }

    private fun startCamera() {
        val providerFuture = androidx.camera.lifecycle.ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setFlashMode(if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF)
                .build()
            val recorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(Quality.HD, FallbackStrategy.higherQualityOrLowerThan(Quality.HD)))
                .build()
            videoCapture = VideoCapture.withOutput(recorder)
            try {
                provider.unbindAll()
                camera = provider.bindToLifecycle(
                    this,
                    CameraSelector.Builder().requireLensFacing(lens).build(),
                    preview, imageCapture, videoCapture
                )
                camera?.cameraControl?.enableTorch(flashOn)
            } catch (e: Exception) {
                toast("تعذر تشغيل الكاميرا على هذا الوضع")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun toggleFlash() {
        flashOn = !flashOn
        flashButton.text = if (flashOn) "⚡ ON" else "⚡ OFF"
        imageCapture?.flashMode = if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        camera?.cameraControl?.enableTorch(flashOn)
    }

    private fun cycleTimer() {
        timerSeconds = when (timerSeconds) { 0 -> 3; 3 -> 5; 5 -> 10; else -> 0 }
        timerButton.text = if (timerSeconds == 0) "⏱ OFF" else "⏱ ${timerSeconds}s"
    }

    private fun switchCamera() {
        lens = if (lens == CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
        startCamera()
    }

    private fun updateStatus() {
        status.text = if (liveMode) "PHOTO  •  LIVE PHOTO" else "PHOTO"
    }

    private fun capturePhoto() {
        if (recording != null) return
        val capture = imageCapture ?: return toast("الكاميرا لسه بتجهز")
        shutter.isEnabled = false
        val doCapture = {
            val name = "SEMO_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())}"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.jpg")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SEMO Camera")
            }
            val output = ImageCapture.OutputFileOptions.Builder(
                contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            ).build()
            capture.takePicture(output, cameraExecutor, object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    runOnUiThread {
                        shutter.isEnabled = true
                        toast("تم حفظ الصورة في الاستديو")
                        if (liveMode) recordMotionClip(name)
                    }
                }
                override fun onError(exc: ImageCaptureException) {
                    runOnUiThread { shutter.isEnabled = true; toast("فشل التقاط الصورة") }
                }
            })
        }
        if (timerSeconds > 0) {
            val seconds = timerSeconds
            object : CountDownTimer(seconds * 1000L, 1000L) {
                override fun onTick(ms: Long) { runOnUiThread { status.text = "استعد... ${((ms + 999) / 1000)}" } }
                override fun onFinish() { updateStatus(); doCapture() }
            }.start()
        } else doCapture()
    }

    private fun recordMotionClip(baseName: String) {
        val vc = videoCapture ?: return
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "${baseName}_LIVE.mp4")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/SEMO Camera")
        }
        val options = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values).build()
        try {
            val pending = vc.output.prepareRecording(this, options)
            val configured = if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                pending.withAudioEnabled()
            } else pending
            recording = configured.start(ContextCompat.getMainExecutor(this)) { event ->
                    if (event is VideoRecordEvent.Start) {
                        runOnUiThread { status.text = "● LIVE PHOTO" }
                        shutter.postDelayed({ recording?.stop() }, 2500)
                    } else if (event is VideoRecordEvent.Finalize) {
                        recording = null
                        runOnUiThread { updateStatus(); toast("تم حفظ صورة Live ومقطع الحركة") }
                    }
                }
        } catch (e: Exception) {
            recording = null
            toast("تم حفظ الصورة، لكن تعذر تسجيل الحركة")
        }
    }

    private fun openStudio() {
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try { startActivity(intent) } catch (_: Exception) { toast("افتح تطبيق المعرض لمشاهدة الصور") }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        super.onDestroy()
        recording?.stop()
        cameraExecutor.shutdown()
    }
}
