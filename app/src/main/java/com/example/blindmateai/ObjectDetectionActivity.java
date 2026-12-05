
package com.example.blindmateai;

import android.Manifest;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.os.Bundle;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.util.Size;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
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
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class ObjectDetectionActivity extends AppCompatActivity {

    private static final String TAG = "BLINDMATE_MODEL";
    private static final String MODEL_FILE =
            "efficientdet_lite0_int8.tflite";

    private static final int CAMERA_PERMISSION_CODE = 101;

    // Fast detection settings
    private static final int REQUIRED_STABLE_FRAMES = 2;
    private static final long RESET_OBJECT_AFTER_MS = 1600;

    private PreviewView cameraPreview;
    private TextView txtDetectionResult;
    private Button btnBack;
    private Button btnCapture;

    private ObjectDetector objectDetector;
    private ImageCapture imageCapture;
    private TextToSpeech tts;

    private ExecutorService cameraExecutor;
    private ProcessCameraProvider cameraProvider;

    private final AtomicBoolean isProcessing =
            new AtomicBoolean(false);

    private boolean ttsReady = false;
    private boolean captureInProgress = false;

    private String lastSpokenLabel = "";
    private String candidateLabel = "";
    private int candidateFrameCount = 0;

    private long lastObjectDetectedTime = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_object_detection);

        cameraPreview = findViewById(R.id.cameraPreview);
        txtDetectionResult = findViewById(R.id.txtDetectionResult);
        btnBack = findViewById(R.id.btnBack);
        btnCapture = findViewById(R.id.btnCapture);

        cameraExecutor = Executors.newSingleThreadExecutor();

        btnBack.setOnClickListener(v -> finish());
        btnCapture.setOnClickListener(v -> capturePhoto());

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

        txtDetectionResult.setText("Loading AI model...");

        loadObjectDetector();
    }

    private void loadObjectDetector() {
        try {
            AssetManager assetManager = getAssets();

            try (InputStream input =
                         assetManager.open(MODEL_FILE)) {

                int modelSize = input.available();

                Log.d(TAG, "Model size: " + modelSize);

                if (modelSize < 1000000) {
                    throw new Exception(
                            "Model file appears incomplete."
                    );
                }
            }

            ObjectDetector.ObjectDetectorOptions options =
                    ObjectDetector.ObjectDetectorOptions.builder()
                            .setScoreThreshold(0.40f)
                            .setMaxResults(5)
                            .build();

            objectDetector =
                    ObjectDetector.createFromFileAndOptions(
                            this,
                            MODEL_FILE,
                            options
                    );

            Log.d(TAG, "AI MODEL LOADED");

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
                    new String[]{Manifest.permission.CAMERA},
                    CAMERA_PERMISSION_CODE
            );
        }
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraFuture =
                ProcessCameraProvider.getInstance(this);

        cameraFuture.addListener(() -> {
            try {
                cameraProvider = cameraFuture.get();

                Preview preview = new Preview.Builder().build();

                preview.setSurfaceProvider(
                        cameraPreview.getSurfaceProvider()
                );

                // Lower resolution helps faster processing
                ImageAnalysis imageAnalysis =
                        new ImageAnalysis.Builder()
                                .setTargetResolution(
                                        new Size(320, 240)
                                )
                                .setBackpressureStrategy(
                                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                                )
                                .setOutputImageFormat(
                                        ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888
                                )
                                .build();

                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(
                                ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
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
                        imageAnalysis,
                        imageCapture
                );

                runOnUiThread(() ->
                        txtDetectionResult.setText(
                                "Camera ready. Point at an object."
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

    private Bitmap rotateBitmap(Bitmap bitmap, int rotation) {
        if (rotation == 0) {
            return bitmap;
        }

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

        if (rotated != bitmap) {
            bitmap.recycle();
        }

        return rotated;
    }

    private Bitmap convertImage(ImageProxy image) {
        ImageProxy.PlaneProxy plane = image.getPlanes()[0];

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

                int index = y * rowStride + x * pixelStride;
                int pixelIndex = y * width + x;

                if (index + 3 >= bytes.length) {
                    pixels[pixelIndex] = Color.BLACK;
                    continue;
                }

                int r = bytes[index] & 0xFF;
                int g = bytes[index + 1] & 0xFF;
                int b = bytes[index + 2] & 0xFF;
                int a = bytes[index + 3] & 0xFF;

                pixels[pixelIndex] = Color.argb(a, r, g, b);
            }
        }

        Bitmap bitmap = Bitmap.createBitmap(
                pixels,
                width,
                height,
                Bitmap.Config.ARGB_8888
        );

        return rotateBitmap(
                bitmap,
                image.getImageInfo().getRotationDegrees()
        );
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
            detectAndDisplay(bitmap, false);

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

    private void capturePhoto() {
        if (imageCapture == null) {
            speak("Camera is not ready yet.");
            return;
        }

        if (captureInProgress) {
            return;
        }

        captureInProgress = true;

        btnCapture.setEnabled(false);
        btnCapture.setText("Capturing...");

        txtDetectionResult.setText(
                "Capturing photo..."
        );

        imageCapture.takePicture(
                ContextCompat.getMainExecutor(this),

                new ImageCapture.OnImageCapturedCallback() {

                    @Override
                    public void onCaptureSuccess(
                            @NonNull ImageProxy image
                    ) {
                        ByteBuffer buffer =
                                image.getPlanes()[0].getBuffer();

                        buffer.rewind();

                        byte[] imageBytes =
                                new byte[buffer.remaining()];

                        buffer.get(imageBytes);

                        int rotation =
                                image.getImageInfo().getRotationDegrees();

                        image.close();

                        cameraExecutor.execute(() -> {
                            Bitmap bitmap = null;

                            try {
                                bitmap = BitmapFactory.decodeByteArray(
                                        imageBytes,
                                        0,
                                        imageBytes.length
                                );

                                if (bitmap == null) {
                                    throw new Exception(
                                            "Could not read captured photo."
                                    );
                                }

                                bitmap = rotateBitmap(bitmap, rotation);

                                detectAndDisplay(bitmap, true);

                            } catch (Exception e) {
                                Log.e(TAG, "PHOTO DETECTION FAILED", e);

                                runOnUiThread(() -> {
                                    txtDetectionResult.setText(
                                            "Photo Error: " + e.getMessage()
                                    );

                                    speak(
                                            "Sorry, I could not analyze this photo."
                                    );

                                    resetCaptureButton();
                                });

                            } finally {
                                if (bitmap != null
                                        && !bitmap.isRecycled()) {
                                    bitmap.recycle();
                                }
                            }
                        });
                    }

                    @Override
                    public void onError(
                            @NonNull ImageCaptureException exception
                    ) {
                        Log.e(TAG, "PHOTO CAPTURE FAILED", exception);

                        runOnUiThread(() -> {
                            txtDetectionResult.setText(
                                    "Could not capture photo. Try again."
                            );

                            speak(
                                    "Photo capture failed. Please try again."
                            );

                            resetCaptureButton();
                        });
                    }
                }
        );
    }

    private void detectAndDisplay(
            Bitmap bitmap,
            boolean isCapturedPhoto
    ) {
        if (objectDetector == null) {
            throw new IllegalStateException(
                    "AI model is not ready."
            );
        }

        TensorImage tensorImage =
                TensorImage.fromBitmap(bitmap);

        List<Detection> detections =
                objectDetector.detect(tensorImage);

        StringBuilder display = new StringBuilder();
        Set<String> detectedObjects = new TreeSet<>();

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

            label = label.replace("_", " ").trim();

            detectedObjects.add(label);

            display.append(label)
                    .append(" - ")
                    .append(String.format(
                            Locale.US,
                            "%.0f%%",
                            confidence * 100
                    ))
                    .append("\n");
        }

        String spokenObjects =
                String.join(", ", detectedObjects);

        String resultText;

        if (display.length() == 0) {
            resultText =
                    "No objects detected. Try another angle.";
        } else {
            resultText = "Objects detected:\n" + display;
        }

        final String finalResult = resultText;
        final String finalSpokenObjects = spokenObjects;

        // Confirm object in only 2 frames before speaking
        boolean shouldSpeakLive = false;

        if (!isCapturedPhoto) {
            long now = SystemClock.elapsedRealtime();

            if (finalSpokenObjects.isEmpty()) {
                candidateLabel = "";
                candidateFrameCount = 0;

                if (now - lastObjectDetectedTime
                        > RESET_OBJECT_AFTER_MS) {
                    lastSpokenLabel = "";
                }

            } else {
                lastObjectDetectedTime = now;

                if (finalSpokenObjects.equals(candidateLabel)) {
                    candidateFrameCount++;
                } else {
                    candidateLabel = finalSpokenObjects;
                    candidateFrameCount = 1;
                }

                if (candidateFrameCount >= REQUIRED_STABLE_FRAMES
                        && !finalSpokenObjects.equals(lastSpokenLabel)) {

                    lastSpokenLabel = finalSpokenObjects;
                    shouldSpeakLive = true;
                }
            }
        }

        final boolean announceLive = shouldSpeakLive;

        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }

            txtDetectionResult.setText(finalResult);

            if (isCapturedPhoto) {
                if (finalSpokenObjects.isEmpty()) {
                    speak(
                            "Photo captured, but I could not identify any objects."
                    );
                } else {
                    speak(
                            "In the captured photo, I can see "
                                    + finalSpokenObjects
                    );
                }

                resetCaptureButton();

            } else if (announceLive
                    && ttsReady
                    && tts != null) {

                tts.speak(
                        "I can see " + finalSpokenObjects,
                        TextToSpeech.QUEUE_FLUSH,
                        null,
                        "object_voice"
                );
            }
        });
    }

    private void resetCaptureButton() {
        captureInProgress = false;

        btnCapture.setEnabled(true);
        btnCapture.setText("Capture & Detect");
    }

    private void speak(String message) {
        if (tts != null && ttsReady) {
            tts.speak(
                    message,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "blindmate_message"
            );
        }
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
        if (cameraProvider != null) {
            cameraProvider.unbindAll();
        }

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

        super.onDestroy();
    }
}
