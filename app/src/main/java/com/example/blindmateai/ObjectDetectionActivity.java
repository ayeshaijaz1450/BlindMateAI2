
package com.example.blindmateai;

import android.Manifest;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;

import org.tensorflow.lite.support.image.TensorImage;
import org.tensorflow.lite.task.vision.detector.Detection;
import org.tensorflow.lite.task.vision.detector.ObjectDetector;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class ObjectDetectionActivity extends AppCompatActivity {

    private static final String TAG = "BLINDMATE_MODEL";
    private static final String MODEL_FILE =
            "efficientdet_lite0_int8.tflite";

    private static final int CAMERA_PERMISSION_CODE = 101;

    private PreviewView cameraPreview;
    private TextView txtDetectionResult;
    private Button btnBack;

    private ObjectDetector objectDetector;
    private TextToSpeech tts;

    private ExecutorService cameraExecutor;

    private final AtomicBoolean isProcessing =
            new AtomicBoolean(false);

    private boolean ttsReady = false;

    private String lastSpokenLabel = "";
    private long lastSpokenTime = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_object_detection);

        cameraPreview = findViewById(R.id.cameraPreview);
        txtDetectionResult = findViewById(R.id.txtDetectionResult);
        btnBack = findViewById(R.id.btnBack);

        cameraExecutor = Executors.newSingleThreadExecutor();

        btnBack.setOnClickListener(v -> finish());

        cameraPreview.setScaleType(
                PreviewView.ScaleType.FILL_CENTER
        );

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int result = tts.setLanguage(Locale.US);

                ttsReady =
                        result != TextToSpeech.LANG_MISSING_DATA
                                && result != TextToSpeech.LANG_NOT_SUPPORTED;
            }
        });

        txtDetectionResult.setText("Checking AI model...");

        loadObjectDetector();
    }

    private void loadObjectDetector() {

        try {

            // Check whether model exists in assets
            AssetManager assetManager = getAssets();

            try (InputStream input =
                         assetManager.open(MODEL_FILE)) {

                int modelSize = input.available();

                Log.d(TAG, "Model found. Size: " + modelSize);

                if (modelSize < 1000000) {
                    throw new Exception(
                            "Model file appears incomplete. Download it again."
                    );
                }
            }

            // Configure detector
            ObjectDetector.ObjectDetectorOptions options =
                    ObjectDetector.ObjectDetectorOptions.builder()
                            .setScoreThreshold(0.45f)
                            .setMaxResults(5)
                            .build();

            // Load model directly from assets
            objectDetector =
                    ObjectDetector.createFromFileAndOptions(
                            this,
                            MODEL_FILE,
                            options
                    );

            Log.d(TAG, "AI MODEL LOADED SUCCESSFULLY");

            txtDetectionResult.setText(
                    "AI Ready! Starting camera..."
            );

            checkCameraPermission();

        } catch (Exception e) {

            Log.e(TAG, "MODEL LOADING FAILED", e);

            String error = e.getMessage();

            if (error == null) {
                error = e.getClass().getSimpleName();
            }

            txtDetectionResult.setText(
                    "Model Error: " + error
            );

            Toast.makeText(
                    this,
                    "AI model could not load: " + error,
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    private void checkCameraPermission() {

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED) {

            startCamera();

        } else {

            ActivityCompat.requestPermissions(
                    this,
                    new String[]{
                            Manifest.permission.CAMERA
                    },
                    CAMERA_PERMISSION_CODE
            );
        }
    }

    private void startCamera() {

        ListenableFuture<ProcessCameraProvider> cameraFuture =
                ProcessCameraProvider.getInstance(this);

        cameraFuture.addListener(() -> {

            try {

                ProcessCameraProvider cameraProvider =
                        cameraFuture.get();

                Preview preview =
                        new Preview.Builder().build();

                preview.setSurfaceProvider(
                        cameraPreview.getSurfaceProvider()
                );

                ImageAnalysis imageAnalysis =
                        new ImageAnalysis.Builder()
                                .setBackpressureStrategy(
                                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                                )
                                .setOutputImageFormat(
                                        ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888
                                )
                                .build();

                imageAnalysis.setAnalyzer(
                        cameraExecutor,
                        this::detectObjects
                );

                cameraProvider.unbindAll();

                cameraProvider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageAnalysis
                );

                runOnUiThread(() ->
                        txtDetectionResult.setText(
                                "Camera started. Looking for objects..."
                        )
                );

            } catch (Exception e) {

                Log.e(TAG, "CAMERA START FAILED", e);

                runOnUiThread(() ->
                        txtDetectionResult.setText(
                                "Camera Error: " + e.getMessage()
                        )
                );
            }

        }, ContextCompat.getMainExecutor(this));
    }

    private Bitmap convertImage(ImageProxy image) {

        ImageProxy.PlaneProxy plane =
                image.getPlanes()[0];

        ByteBuffer buffer = plane.getBuffer();
        buffer.rewind();

        int width = image.getWidth();
        int height = image.getHeight();

        int rowStride = plane.getRowStride();
        int pixelStride = plane.getPixelStride();

        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);

        int[] pixels = new int[width * height];

        for (int y = 0; y < height; y++) {

            for (int x = 0; x < width; x++) {

                int index =
                        y * rowStride + x * pixelStride;

                int pixelIndex = y * width + x;

                if (index + 3 >= bytes.length) {
                    pixels[pixelIndex] = Color.BLACK;
                    continue;
                }

                int r = bytes[index] & 0xFF;
                int g = bytes[index + 1] & 0xFF;
                int b = bytes[index + 2] & 0xFF;
                int a = bytes[index + 3] & 0xFF;

                pixels[pixelIndex] =
                        Color.argb(a, r, g, b);
            }
        }

        Bitmap bitmap = Bitmap.createBitmap(
                pixels,
                width,
                height,
                Bitmap.Config.ARGB_8888
        );

        int rotation =
                image.getImageInfo().getRotationDegrees();

        if (rotation != 0) {

            Matrix matrix = new Matrix();
            matrix.postRotate(rotation);

            Bitmap rotated = Bitmap.createBitmap(
                    bitmap,
                    0,
                    0,
                    bitmap.getWidth(),
                    bitmap.getHeight(),
                    matrix,
                    true
            );

            bitmap.recycle();
            bitmap = rotated;
        }

        return bitmap;
    }

    private void detectObjects(ImageProxy image) {

        if (!isProcessing.compareAndSet(false, true)) {
            image.close();
            return;
        }

        Bitmap bitmap = null;

        try {

            if (objectDetector == null) {
                return;
            }

            bitmap = convertImage(image);

            TensorImage tensorImage =
                    TensorImage.fromBitmap(bitmap);

            List<Detection> detections =
                    objectDetector.detect(tensorImage);

            showDetectionResults(detections);

        } catch (Exception e) {

            Log.e(TAG, "OBJECT DETECTION FAILED", e);

            runOnUiThread(() ->
                    txtDetectionResult.setText(
                            "Detection Error: " + e.getMessage()
                    )
            );

        } finally {

            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }

            image.close();
            isProcessing.set(false);
        }
    }

    private void showDetectionResults(
            List<Detection> detections
    ) {

        StringBuilder display = new StringBuilder();
        StringBuilder speech = new StringBuilder();

        for (Detection detection : detections) {

            if (detection.getCategories().isEmpty()) {
                continue;
            }

            String label = detection.getCategories()
                    .get(0)
                    .getLabel();

            float confidence = detection.getCategories()
                    .get(0)
                    .getScore();

            if (label == null || label.trim().isEmpty()) {
                continue;
            }

            label = label.replace("_", " ");

            display.append(label)
                    .append(" - ")
                    .append(String.format(
                            Locale.US,
                            "%.0f%%",
                            confidence * 100
                    ))
                    .append("\n");

            if (speech.length() > 0) {
                speech.append(", ");
            }

            speech.append(label);
        }

        String resultText;

        if (display.length() == 0) {
            resultText = "Looking for objects...";
        } else {
            resultText =
                    "Objects detected:\n" + display;
        }

        String spokenObjects = speech.toString();

        runOnUiThread(() -> {

            txtDetectionResult.setText(resultText);

            if (!spokenObjects.isEmpty()
                    && ttsReady
                    && tts != null) {

                long currentTime =
                        System.currentTimeMillis();

                if (!spokenObjects.equals(lastSpokenLabel)
                        || currentTime - lastSpokenTime > 5000) {

                    lastSpokenLabel = spokenObjects;
                    lastSpokenTime = currentTime;

                    tts.speak(
                            "I can see " + spokenObjects,
                            TextToSpeech.QUEUE_FLUSH,
                            null,
                            "object_voice"
                    );
                }
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            @NonNull String[] permissions,
            @NonNull int[] grantResults
    ) {

        super.onRequestPermissionsResult(
                requestCode,
                permissions,
                grantResults
        );

        if (requestCode == CAMERA_PERMISSION_CODE) {

            if (grantResults.length > 0
                    && grantResults[0] ==
                    PackageManager.PERMISSION_GRANTED) {

                startCamera();

            } else {

                Toast.makeText(
                        this,
                        "Camera permission is required.",
                        Toast.LENGTH_LONG
                ).show();

                finish();
            }
        }
    }

    @Override
    protected void onDestroy() {

        super.onDestroy();

        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
        }

        if (objectDetector != null) {
            objectDetector.close();
            objectDetector = null;
        }

        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
    }
}
