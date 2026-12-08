package com.example.blindmateai;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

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

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ColorDetectionActivity extends AppCompatActivity {

    private PreviewView previewView;
    private TextView txtDetectedColor;
    private Button btnBack;

    private TextToSpeech tts;
    private volatile boolean ttsReady = false;

    private ExecutorService cameraExecutor;

    private static final int CAMERA_PERMISSION_CODE = 201;
    private static final long ANALYSIS_INTERVAL = 200;
    private static final long SPEAK_INTERVAL = 2200;
    private static final int REQUIRED_STABLE_FRAMES = 4;

    // These variables are used by the camera analyzer thread.
    private String candidateColor = "";
    private String lastSpokenColor = "";
    private String lastDisplayedColor = "";

    private int stableCount = 0;

    private long lastAnalysisTime = 0;
    private long lastSpokenTime = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_color_detection);

        previewView = findViewById(R.id.previewView);
        txtDetectedColor = findViewById(R.id.txtDetectedColor);
        btnBack = findViewById(R.id.btnBack);

        txtDetectedColor.setText("Searching for colors...");

        cameraExecutor = Executors.newSingleThreadExecutor();

        initializeTTS();

        btnBack.setOnClickListener(v -> finish());

        if (ContextCompat.checkSelfPermission(
                this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {

            startCamera();

        } else {

            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.CAMERA},
                    CAMERA_PERMISSION_CODE
            );
        }
    }

    private void initializeTTS() {

        tts = new TextToSpeech(this, status -> {

            if (status == TextToSpeech.SUCCESS) {

                int result = tts.setLanguage(Locale.US);

                if (result != TextToSpeech.LANG_MISSING_DATA
                        && result != TextToSpeech.LANG_NOT_SUPPORTED) {

                    tts.setSpeechRate(0.9f);
                    ttsReady = true;

                    tts.speak(
                            "Color detection is ready. Place an object in the center.",
                            TextToSpeech.QUEUE_FLUSH,
                            null,
                            "COLOR_READY"
                    );
                }
            }
        });
    }

    private void startCamera() {

        ListenableFuture<ProcessCameraProvider> cameraProviderFuture =
                ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {

            try {

                ProcessCameraProvider cameraProvider =
                        cameraProviderFuture.get();

                Preview preview = new Preview.Builder().build();

                preview.setSurfaceProvider(
                        previewView.getSurfaceProvider()
                );

                ImageAnalysis imageAnalysis =
                        new ImageAnalysis.Builder()
                                .setBackpressureStrategy(
                                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                                )
                                .setImageQueueDepth(1)
                                .build();

                imageAnalysis.setAnalyzer(cameraExecutor, image -> {

                    try {

                        long now = System.currentTimeMillis();

                        if (now - lastAnalysisTime < ANALYSIS_INTERVAL) {
                            return;
                        }

                        lastAnalysisTime = now;

                        String color = detectCenterColor(image);

                        if (color.equals("Unknown")) {
                            return;
                        }

                        if (color.equals(candidateColor)) {
                            stableCount++;
                        } else {
                            candidateColor = color;
                            stableCount = 1;
                        }

                        if (stableCount >= REQUIRED_STABLE_FRAMES) {

                            if (!color.equals(lastDisplayedColor)) {

                                lastDisplayedColor = color;

                                runOnUiThread(() -> {

                                    if (!isFinishing() && !isDestroyed()) {
                                        txtDetectedColor.setText(
                                                "Detected Color: " + color
                                        );
                                    }
                                });
                            }

                            if (ttsReady
                                    && !color.equals(lastSpokenColor)
                                    && now - lastSpokenTime > SPEAK_INTERVAL) {

                                lastSpokenColor = color;
                                lastSpokenTime = now;

                                runOnUiThread(() -> {

                                    if (!isFinishing()
                                            && !isDestroyed()
                                            && tts != null
                                            && ttsReady) {

                                        tts.speak(
                                                "The color is " + color,
                                                TextToSpeech.QUEUE_FLUSH,
                                                null,
                                                "COLOR_" + System.currentTimeMillis()
                                        );
                                    }
                                });
                            }
                        }

                    } catch (Exception e) {
                        // Ignore individual frame errors.
                    } finally {
                        image.close();
                    }
                });

                CameraSelector cameraSelector =
                        CameraSelector.DEFAULT_BACK_CAMERA;

                cameraProvider.unbindAll();

                cameraProvider.bindToLifecycle(
                        this,
                        cameraSelector,
                        preview,
                        imageAnalysis
                );

            } catch (Exception e) {

                runOnUiThread(() -> Toast.makeText(
                        this,
                        "Unable to start camera: " + e.getMessage(),
                        Toast.LENGTH_LONG
                ).show());
            }

        }, ContextCompat.getMainExecutor(this));
    }

    private String detectCenterColor(ImageProxy image) {

        if (image.getPlanes() == null || image.getPlanes().length < 3) {
            return "Unknown";
        }

        ImageProxy.PlaneProxy[] planes = image.getPlanes();

        ByteBuffer yBuffer = planes[0].getBuffer();
        ByteBuffer uBuffer = planes[1].getBuffer();
        ByteBuffer vBuffer = planes[2].getBuffer();

        int yBase = yBuffer.position();
        int uBase = uBuffer.position();
        int vBase = vBuffer.position();

        int yRowStride = planes[0].getRowStride();
        int yPixelStride = planes[0].getPixelStride();

        int uRowStride = planes[1].getRowStride();
        int uPixelStride = planes[1].getPixelStride();

        int vRowStride = planes[2].getRowStride();
        int vPixelStride = planes[2].getPixelStride();

        int width = image.getWidth();
        int height = image.getHeight();

        int centerX = width / 2;
        int centerY = height / 2;

        // Analyze a larger central region.
        int regionWidth = Math.max(24, width / 5);
        int regionHeight = Math.max(24, height / 5);

        int startX = Math.max(0, centerX - regionWidth / 2);
        int endX = Math.min(width, centerX + regionWidth / 2);

        int startY = Math.max(0, centerY - regionHeight / 2);
        int endY = Math.min(height, centerY + regionHeight / 2);

        int stepX = Math.max(1, regionWidth / 20);
        int stepY = Math.max(1, regionHeight / 20);

        Map<String, Integer> colorVotes = new HashMap<>();

        int totalSamples = 0;

        for (int y = startY; y < endY; y += stepY) {

            for (int x = startX; x < endX; x += stepX) {

                int yIndex = yBase + y * yRowStride + x * yPixelStride;

                int uIndex = uBase + (y / 2) * uRowStride
                        + (x / 2) * uPixelStride;

                int vIndex = vBase + (y / 2) * vRowStride
                        + (x / 2) * vPixelStride;

                if (yIndex < yBase || yIndex >= yBuffer.limit()
                        || uIndex < uBase || uIndex >= uBuffer.limit()
                        || vIndex < vBase || vIndex >= vBuffer.limit()) {
                    continue;
                }

                int yValue = yBuffer.get(yIndex) & 0xff;
                int uValue = uBuffer.get(uIndex) & 0xff;
                int vValue = vBuffer.get(vIndex) & 0xff;

                int c = Math.max(0, yValue - 16);
                int d = uValue - 128;
                int e = vValue - 128;

                int red = clamp((298 * c + 409 * e + 128) >> 8);
                int green = clamp(
                        (298 * c - 100 * d - 208 * e + 128) >> 8
                );
                int blue = clamp((298 * c + 516 * d + 128) >> 8);

                float[] hsv = new float[3];

                Color.RGBToHSV(red, green, blue, hsv);

                String detected = classifyColor(
                        hsv[0], hsv[1], hsv[2]
                );

                colorVotes.put(
                        detected,
                        colorVotes.getOrDefault(detected, 0) + 1
                );

                totalSamples++;
            }
        }

        if (totalSamples == 0) {
            return "Unknown";
        }

        String dominantColor = "Unknown";
        int highestVotes = 0;

        for (Map.Entry<String, Integer> entry : colorVotes.entrySet()) {

            if (entry.getValue() > highestVotes) {

                highestVotes = entry.getValue();
                dominantColor = entry.getKey();
            }
        }

        // Avoid announcing colors when the central region is too mixed.
        if (highestVotes < totalSamples * 0.30f) {
            return "Unknown";
        }

        return dominantColor;
    }

    private String classifyColor(float hue, float saturation, float value) {

        if (value < 0.16f) {
            return "Black";
        }

        if (saturation < 0.17f) {

            if (value > 0.85f) {
                return "White";
            }

            if (value > 0.60f) {
                return "Light Gray";
            }

            if (value < 0.30f) {
                return "Dark Gray";
            }

            return "Gray";
        }

        String baseColor;

        if (hue < 10 || hue >= 350) {

            baseColor = "Red";

        } else if (hue < 35) {

            if (value < 0.55f && saturation > 0.35f) {
                baseColor = "Brown";
            } else {
                baseColor = "Orange";
            }

        } else if (hue < 65) {

            baseColor = "Yellow";

        } else if (hue < 165) {

            baseColor = "Green";

        } else if (hue < 195) {

            baseColor = "Cyan";

        } else if (hue < 255) {

            baseColor = "Blue";

        } else if (hue < 290) {

            baseColor = "Purple";

        } else if (hue < 320) {

            baseColor = "Violet";

        } else {

            baseColor = "Pink";
        }

        if (value < 0.30f) {
            return "Dark " + baseColor;
        }

        if (value > 0.88f && saturation < 0.65f) {
            return "Light " + baseColor;
        }

        return baseColor;
    }

    private int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {

        super.onRequestPermissionsResult(
                requestCode, permissions, grantResults
        );

        if (requestCode == CAMERA_PERMISSION_CODE) {

            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {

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

        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
        }

        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }

        super.onDestroy();
    }
}
