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

    private static final int CAMERA_PERMISSION_CODE = 201;
    private static final int REQUIRED_STABLE_FRAMES = 3;
    private static final long ANALYSIS_INTERVAL = 450;

    private long lastAnalysisTime = 0;

    private String candidateText = "";
    private String lastSpokenText = "";
    private int stableFrameCount = 0;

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

                int languageResult =
                        textToSpeech.setLanguage(Locale.US);

                if (languageResult != TextToSpeech.LANG_MISSING_DATA
                        && languageResult != TextToSpeech.LANG_NOT_SUPPORTED) {

                    textToSpeech.setAudioAttributes(
                            new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build()
                    );

                    textToSpeech.setSpeechRate(0.9f);

                    ttsReady = true;

                    runOnUiThread(() -> {
                        txtStatus.setText(
                                "Voice ready. Point camera towards text."
                        );

                        speak("Hello! Text reader is ready. Point your camera towards the document.");
                    });

                } else {

                    runOnUiThread(() ->
                            txtStatus.setText(
                                    "English voice data is not available on this phone."
                            )
                    );
                }

            } else {

                runOnUiThread(() ->
                        txtStatus.setText(
                                "Text to speech initialization failed. Check phone TTS settings."
                        )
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

                        runOnUiThread(() -> {

                            isReading = false;

                            if (!isFinishing()) {
                                txtStatus.setText(
                                        "Reading complete. Point camera at another text."
                                );
                            }
                        });
                    }

                    @Override
                    public void onError(String utteranceId) {

                        runOnUiThread(() -> {
                            isReading = false;
                            txtStatus.setText(
                                    "Voice error. Check phone TTS settings."
                            );
                        });
                    }
                }
        );
    }

    private void speak(String message) {

        if (textToSpeech == null || !ttsReady) {
            return;
        }

        Bundle params = new Bundle();
        params.putFloat(
                TextToSpeech.Engine.KEY_PARAM_VOLUME,
                1.0f
        );

        int result = textToSpeech.speak(
                message,
                TextToSpeech.QUEUE_FLUSH,
                params,
                "STATUS_MESSAGE"
        );

        if (result == TextToSpeech.ERROR) {
            txtStatus.setText("Unable to play voice.");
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

        ListenableFuture<ProcessCameraProvider> cameraProviderFuture =
                ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {

            try {

                ProcessCameraProvider cameraProvider =
                        cameraProviderFuture.get();

                Preview preview = new Preview.Builder().build();

                preview.setSurfaceProvider(
                        cameraPreview.getSurfaceProvider()
                );

                ImageAnalysis imageAnalysis =
                        new ImageAnalysis.Builder()
                                .setBackpressureStrategy(
                                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                                )
                                .build();

                imageAnalysis.setAnalyzer(
                        cameraExecutor,
                        this::analyzeImage
                );

                CameraSelector cameraSelector =
                        CameraSelector.DEFAULT_BACK_CAMERA;

                cameraProvider.unbindAll();

                cameraProvider.bindToLifecycle(
                        this,
                        cameraSelector,
                        preview,
                        imageAnalysis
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

        long currentTime = SystemClock.elapsedRealtime();

        if (currentTime - lastAnalysisTime < ANALYSIS_INTERVAL) {
            imageProxy.close();
            return;
        }

        lastAnalysisTime = currentTime;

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

                    String recognizedText = result.getText().trim();

                    runOnUiThread(() ->
                            handleRecognizedText(recognizedText)
                    );

                })

                .addOnFailureListener(e -> {

                    runOnUiThread(() ->
                            txtStatus.setText("Scanning... Keep document steady.")
                    );

                })

                .addOnCompleteListener(task ->
                        imageProxy.close()
                );
    }

    private void handleRecognizedText(String recognizedText) {

        if (recognizedText == null || recognizedText.trim().length() < 3) {
            return;
        }

        txtDetectionResult.setText(recognizedText);

        String cleanText = recognizedText
                .replaceAll("\\s+", " ")
                .trim();

        if (cleanText.equals(candidateText)) {
            stableFrameCount++;
        } else {
            candidateText = cleanText;
            stableFrameCount = 1;
        }

        if (stableFrameCount >= REQUIRED_STABLE_FRAMES
                && !cleanText.equals(lastSpokenText)
                && !isReading
                && ttsReady) {

            lastSpokenText = cleanText;
            readText(recognizedText);
        }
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
