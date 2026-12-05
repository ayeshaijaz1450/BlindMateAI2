package com.example.blindmateai;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.os.Bundle;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.View;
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
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TextReaderActivity extends AppCompatActivity {

    private PreviewView cameraPreview;
    private TextView txtDetectionResult;
    private TextView txtStatus;
    private Button btnStopReading;
    private Button btnBack;

    private TextRecognizer textRecognizer;
    private TextToSpeech textToSpeech;
    private ExecutorService cameraExecutor;

    private boolean ttsReady = false;
    private boolean isReading = false;
    private boolean manualStop = false;

    private static final int CAMERA_PERMISSION_CODE = 201;
    private static final long ANALYSIS_INTERVAL = 500;
    private static final long SPEECH_COOLDOWN = 2500;

    private long lastAnalysisTime = 0;
    private long lastSpeechTime = 0;

    private String lastSpokenText = "";
    private String currentDetectedText = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_text_reader);

        cameraPreview = findViewById(R.id.cameraPreview);
        txtDetectionResult = findViewById(R.id.txtDetectionResult);
        txtStatus = findViewById(R.id.txtStatus);
        btnStopReading = findViewById(R.id.btnStopReading);
        btnBack = findViewById(R.id.btnBack);

        cameraExecutor = Executors.newSingleThreadExecutor();

        textRecognizer = TextRecognition.getClient(
                TextRecognizerOptions.DEFAULT_OPTIONS
        );

        initializeTextToSpeech();

        btnStopReading.setOnClickListener(v -> {
            manualStop = true;

            if (textToSpeech != null) {
                textToSpeech.stop();
            }

            isReading = false;
            txtStatus.setText("Reading stopped.");
        });

        btnBack.setOnClickListener(v -> finish());

        checkCameraPermission();
    }

    private void initializeTextToSpeech() {

        textToSpeech = new TextToSpeech(this, status -> {

            if (status == TextToSpeech.SUCCESS) {

                int result = textToSpeech.setLanguage(Locale.US);

                if (result != TextToSpeech.LANG_MISSING_DATA &&
                        result != TextToSpeech.LANG_NOT_SUPPORTED) {

                    textToSpeech.setAudioAttributes(
                            new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build()
                    );

                    textToSpeech.setSpeechRate(0.9f);
                    ttsReady = true;

                    runOnUiThread(() ->
                            txtStatus.setText("Voice ready. Scanning text...")
                    );

                } else {
                    runOnUiThread(() ->
                            txtStatus.setText("English voice is not available.")
                    );
                }

            } else {
                runOnUiThread(() ->
                        txtStatus.setText("Voice initialization failed.")
                );
            }
        });

        textToSpeech.setOnUtteranceProgressListener(
                new UtteranceProgressListener() {

                    @Override
                    public void onStart(String utteranceId) {
                    }

                    @Override
                    public void onDone(String utteranceId) {

                        if ("OCR_READING".equals(utteranceId)) {
                            runOnUiThread(() -> {
                                isReading = false;

                                if (!isFinishing()) {
                                    txtStatus.setText("Reading complete. Scanning...");
                                }
                            });
                        }
                    }

                    @Override
                    public void onError(String utteranceId) {

                        if ("OCR_READING".equals(utteranceId)) {
                            runOnUiThread(() -> {
                                isReading = false;
                                txtStatus.setText("Voice reading failed.");
                            });
                        }
                    }
                }
        );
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

        ListenableFuture<ProcessCameraProvider> future =
                ProcessCameraProvider.getInstance(this);

        future.addListener(() -> {

            try {

                ProcessCameraProvider provider = future.get();

                Preview preview = new Preview.Builder().build();

                preview.setSurfaceProvider(
                        cameraPreview.getSurfaceProvider()
                );

                ImageAnalysis analysis =
                        new ImageAnalysis.Builder()
                                .setBackpressureStrategy(
                                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                                )
                                .build();

                analysis.setAnalyzer(
                        cameraExecutor,
                        this::analyzeImage
                );

                provider.unbindAll();

                provider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                );

                runOnUiThread(() ->
                        txtStatus.setText("Camera active. Scanning...")
                );

            } catch (Exception e) {

                runOnUiThread(() ->
                        txtStatus.setText("Camera could not start.")
                );
            }

        }, ContextCompat.getMainExecutor(this));
    }

    private void analyzeImage(@NonNull ImageProxy imageProxy) {

        long now = SystemClock.elapsedRealtime();

        if (now - lastAnalysisTime < ANALYSIS_INTERVAL) {
            imageProxy.close();
            return;
        }

        lastAnalysisTime = now;

        android.media.Image mediaImage = imageProxy.getImage();

        if (mediaImage == null) {
            imageProxy.close();
            return;
        }

        InputImage inputImage = InputImage.fromMediaImage(
                mediaImage,
                imageProxy.getImageInfo().getRotationDegrees()
        );

        textRecognizer.process(inputImage)
                .addOnSuccessListener(result -> {

                    String text = result.getText().trim();

                    runOnUiThread(() ->
                            handleRecognizedText(text)
                    );

                })
                .addOnFailureListener(e -> {

                    runOnUiThread(() ->
                            txtStatus.setText("Scanning... Keep text in camera view.")
                    );

                })
                .addOnCompleteListener(task ->
                        imageProxy.close()
                );
    }

    private void handleRecognizedText(String recognizedText) {

        if (recognizedText == null) {
            return;
        }

        String cleanText = recognizedText
                .replaceAll("\\s+", " ")
                .trim();

        if (cleanText.length() < 4) {
            return;
        }

        txtDetectionResult.setText(cleanText);

        if (!cleanText.equals(currentDetectedText)) {

            currentDetectedText = cleanText;
            manualStop = false;
        }

        if (manualStop) {
            return;
        }

        if (!ttsReady || isReading) {
            return;
        }

        if (cleanText.equals(lastSpokenText)) {
            return;
        }

        long now = SystemClock.elapsedRealtime();

        if (now - lastSpeechTime < SPEECH_COOLDOWN) {
            return;
        }

        readText(cleanText);
    }

    private void readText(String text) {

        if (textToSpeech == null || !ttsReady || isReading) {
            return;
        }

        isReading = true;
        txtStatus.setText("Reading detected text...");

        Bundle params = new Bundle();

        params.putFloat(
                TextToSpeech.Engine.KEY_PARAM_VOLUME,
                1.0f
        );

        int result = textToSpeech.speak(
                text,
                TextToSpeech.QUEUE_FLUSH,
                params,
                "OCR_READING"
        );

        if (result == TextToSpeech.ERROR) {

            isReading = false;
            txtStatus.setText("Could not start voice reading.");

        } else {

            lastSpokenText = text;
            lastSpeechTime = SystemClock.elapsedRealtime();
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

            if (grantResults.length > 0 &&
                    grantResults[0] == PackageManager.PERMISSION_GRANTED) {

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

        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
        }

        if (textRecognizer != null) {
            textRecognizer.close();
        }

        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
        }

        super.onDestroy();
    }
}
