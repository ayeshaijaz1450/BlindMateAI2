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

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ColorDetectionActivity extends AppCompatActivity {

    private PreviewView previewView;
    private TextView txtDetectedColor;
    private Button btnBack;

    private TextToSpeech tts;
    private boolean ttsReady = false;

    private ExecutorService cameraExecutor;

    private String lastSpokenColor = "";
    private long lastSpokenTime = 0;

    private static final int CAMERA_PERMISSION_CODE = 201;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_color_detection);

        previewView = findViewById(R.id.previewView);
        txtDetectedColor = findViewById(R.id.txtDetectedColor);
        btnBack = findViewById(R.id.btnBack);

        cameraExecutor = Executors.newSingleThreadExecutor();

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int result = tts.setLanguage(Locale.US);
                ttsReady = result != TextToSpeech.LANG_MISSING_DATA
                        && result != TextToSpeech.LANG_NOT_SUPPORTED;

                if (ttsReady) {
                    tts.speak(
                            "Color detection is ready. Place an object in the center of the camera.",
                            TextToSpeech.QUEUE_FLUSH,
                            null,
                            "COLOR_READY"
                    );
                }
            }
        });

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

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture =
                ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider =
                        cameraProviderFuture.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                ImageAnalysis imageAnalysis =
                        new ImageAnalysis.Builder()
                                .setBackpressureStrategy(
                                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build();

                imageAnalysis.setAnalyzer(cameraExecutor, image -> {
                    try {
                        String color = detectCenterColor(image);

                        runOnUiThread(() -> {
                            if (!isFinishing()) {
                                txtDetectedColor.setText(
                                        "Detected Color: " + color
                                );

                                long now = System.currentTimeMillis();

                                if (!color.equals(lastSpokenColor)
                                        && now - lastSpokenTime > 1800) {

                                    lastSpokenColor = color;
                                    lastSpokenTime = now;

                                    if (ttsReady && tts != null) {
                                        tts.speak(
                                                "The color is " + color,
                                                TextToSpeech.QUEUE_FLUSH,
                                                null,
                                                "COLOR_" + now
                                        );
                                    }
                                }
                            }
                        });

                    } catch (Exception e) {
                        // Ignore a single frame error.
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
                runOnUiThread(() ->
                        Toast.makeText(
                                this,
                                "Unable to start camera: " + e.getMessage(),
                                Toast.LENGTH_LONG
                        ).show()
                );
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private String detectCenterColor(ImageProxy image) {

        ImageProxy.PlaneProxy[] planes = image.getPlanes();

        java.nio.ByteBuffer yBuffer = planes[0].getBuffer();
        java.nio.ByteBuffer uBuffer = planes[1].getBuffer();
        java.nio.ByteBuffer vBuffer = planes[2].getBuffer();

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

        int redTotal = 0;
        int greenTotal = 0;
        int blueTotal = 0;
        int count = 0;

        for (int y = centerY - 12; y <= centerY + 12; y += 3) {
            for (int x = centerX - 12; x <= centerX + 12; x += 3) {

                if (x < 0 || y < 0 || x >= width || y >= height) {
                    continue;
                }

                int yValue = yBuffer.get(
                        y * yRowStride + x * yPixelStride
                ) & 0xff;

                int uValue = uBuffer.get(
                        (y / 2) * uRowStride + (x / 2) * uPixelStride
                ) & 0xff;

                int vValue = vBuffer.get(
                        (y / 2) * vRowStride + (x / 2) * vPixelStride
                ) & 0xff;

                int c = Math.max(0, yValue - 16);
                int d = uValue - 128;
                int e = vValue - 128;

                int r = clamp((298 * c + 409 * e + 128) >> 8);
                int g = clamp((298 * c - 100 * d - 208 * e + 128) >> 8);
                int b = clamp((298 * c + 516 * d + 128) >> 8);

                redTotal += r;
                greenTotal += g;
                blueTotal += b;
                count++;
            }
        }

        if (count == 0) {
            return "Unknown";
        }

        int red = redTotal / count;
        int green = greenTotal / count;
        int blue = blueTotal / count;

        float[] hsv = new float[3];
        Color.RGBToHSV(red, green, blue, hsv);

        float hue = hsv[0];
        float saturation = hsv[1];
        float value = hsv[2];

        if (value < 0.18f) return "Black";

        if (saturation < 0.18f) {
            if (value > 0.82f) return "White";
            if (value < 0.35f) return "Dark Gray";
            return "Gray";
        }

        if (hue < 10 || hue >= 345) return "Red";
        if (hue < 25) return "Orange";
        if (hue < 45) return "Yellow";
        if (hue < 165) return "Green";
        if (hue < 200) return "Cyan";
        if (hue < 255) return "Blue";
        if (hue < 290) return "Purple";
        if (hue < 345) return "Pink";

        return "Unknown";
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
        }

        super.onDestroy();
    }
}
