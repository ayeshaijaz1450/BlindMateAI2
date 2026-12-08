package com.example.blindmateai;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TextReaderActivity extends AppCompatActivity {

    private PreviewView cameraPreview;
    private TextView txtDetectionResult;
    private TextView txtStatus;
    private Button btnStopReading;
    private Button btnBack;

    private TextRecognizer recognizer;
    private TextToSpeech tts;
    private ExecutorService cameraExecutor;

    private boolean ttsReady = false;
    private boolean isReading = false;
    private boolean manualStop = false;

    private static final int CAMERA_PERMISSION_CODE = 201;
    private static final long ANALYSIS_INTERVAL = 500;
    private static final int MAX_CHUNK_LENGTH = 2500;

    private long lastAnalysisTime = 0;

    private String candidateText = "";
    private String lastSpokenText = "";

    private int stableFrames = 0;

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

        recognizer = TextRecognition.getClient(
                TextRecognizerOptions.DEFAULT_OPTIONS
        );

        initializeTTS();

        btnStopReading.setOnClickListener(v -> {
            manualStop = true;
            isReading = false;
            stableFrames = 0;

            if (tts != null) {
                tts.stop();
            }

            txtStatus.setText("Reading stopped.");
        });

        btnBack.setOnClickListener(v -> finish());

        checkCameraPermission();
    }

    // ---------------- TEXT TO SPEECH ----------------

    private void initializeTTS() {

        txtStatus.setText("Initializing voice...");

        tts = new TextToSpeech(this, status -> {

            runOnUiThread(() -> {

                if (status != TextToSpeech.SUCCESS) {
                    ttsReady = false;
                    txtStatus.setText("TTS initialization failed.");
                    return;
                }

                tts.setAudioAttributes(
                        new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                );

                int language = tts.setLanguage(Locale.US);

                if (language == TextToSpeech.LANG_MISSING_DATA ||
                        language == TextToSpeech.LANG_NOT_SUPPORTED) {

                    ttsReady = false;
                    txtStatus.setText("English voice unavailable.");
                    return;
                }

                tts.setSpeechRate(0.9f);
                tts.setPitch(1.0f);

                tts.setOnUtteranceProgressListener(
                        new UtteranceProgressListener() {

                            @Override
                            public void onStart(String id) {
                                runOnUiThread(() -> {
                                    if (!isFinishing()) {
                                        txtStatus.setText("Speaking...");
                                    }
                                });
                            }

                            @Override
                            public void onDone(String id) {
                                runOnUiThread(() -> {

                                    if ("VOICE_TEST".equals(id)) {
                                        txtStatus.setText(
                                                "Voice ready. Scanning text..."
                                        );
                                    }

                                    if ("FINAL_CHUNK".equals(id)) {
                                        isReading = false;

                                        if (!isFinishing()) {
                                            txtStatus.setText(
                                                    "Reading complete. Scanning..."
                                            );
                                        }
                                    }
                                });
                            }

                            @Override
                            public void onError(String id) {
                                runOnUiThread(() -> {
                                    isReading = false;

                                    if (!isFinishing()) {
                                        txtStatus.setText("TTS voice error.");
                                    }
                                });
                            }

                            @Override
                            public void onError(String id, int errorCode) {
                                runOnUiThread(() -> {
                                    isReading = false;

                                    if (!isFinishing()) {
                                        txtStatus.setText(
                                                "TTS error code: " + errorCode
                                        );
                                    }
                                });
                            }
                        }
                );

                ttsReady = true;

                Bundle params = new Bundle();
                params.putFloat(
                        TextToSpeech.Engine.KEY_PARAM_VOLUME,
                        1.0f
                );
                params.putInt(
                        TextToSpeech.Engine.KEY_PARAM_STREAM,
                        AudioManager.STREAM_MUSIC
                );

                int result = tts.speak(
                        "Hello. Text reader voice is working.",
                        TextToSpeech.QUEUE_FLUSH,
                        params,
                        "VOICE_TEST"
                );

                if (result == TextToSpeech.ERROR) {
                    ttsReady = false;
                    txtStatus.setText("TTS speak command failed.");
                } else {
                    txtStatus.setText("Voice test started...");
                }
            });
        });
    }

    // ---------------- CAMERA PERMISSION ----------------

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

    // ---------------- CAMERA ----------------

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
                        txtStatus.setText("Camera active. Scanning text...")
                );

            } catch (Exception e) {

                runOnUiThread(() ->
                        txtStatus.setText("Camera could not start.")
                );
            }

        }, ContextCompat.getMainExecutor(this));
    }

    // ---------------- OCR ANALYSIS ----------------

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

        recognizer.process(inputImage)
                .addOnSuccessListener(result -> {

                    String detectedText = result.getText();

                    runOnUiThread(() ->
                            processDetectedText(detectedText)
                    );
                })
                .addOnFailureListener(e -> {

                    runOnUiThread(() ->
                            txtStatus.setText("Unable to recognize text.")
                    );
                })
                .addOnCompleteListener(task ->
                        imageProxy.close()
                );
    }

    // ---------------- PROCESS DETECTED TEXT ----------------

    private void processDetectedText(String text) {

        if (text == null || isFinishing()) {
            return;
        }

        String cleanText = text
                .replaceAll("[\\t ]+", " ")
                .replaceAll(" *\\n *", "\n")
                .trim();

        if (cleanText.length() < 4) {
            return;
        }

        txtDetectionResult.setText(cleanText);

        if (!cleanText.equals(candidateText)) {

            candidateText = cleanText;
            stableFrames = 1;

            if (!cleanText.equals(lastSpokenText)) {
                manualStop = false;
            }

            return;
        }

        stableFrames++;

        if (stableFrames < 2) {
            return;
        }

        if (!ttsReady || isReading || manualStop) {
            return;
        }

        if (cleanText.equals(lastSpokenText)) {
            return;
        }

        speakText(cleanText);
    }

    // ---------------- SPEAK TEXT ----------------

    private void speakText(String text) {

        if (tts == null || !ttsReady || isReading) {
            return;
        }

        if (text == null || text.trim().isEmpty()) {
            return;
        }

        List<String> chunks = splitText(text);

        if (chunks.isEmpty()) {
            return;
        }

        isReading = true;
        lastSpokenText = text;

        txtStatus.setText("Reading detected text...");

        Bundle params = new Bundle();
        params.putFloat(
                TextToSpeech.Engine.KEY_PARAM_VOLUME,
                1.0f
        );
        params.putInt(
                TextToSpeech.Engine.KEY_PARAM_STREAM,
                AudioManager.STREAM_MUSIC
        );

        for (int i = 0; i < chunks.size(); i++) {

            String chunk = chunks.get(i);

            String id = (i == chunks.size() - 1)
                    ? "FINAL_CHUNK"
                    : "CHUNK_" + i;

            int queueMode = (i == 0)
                    ? TextToSpeech.QUEUE_FLUSH
                    : TextToSpeech.QUEUE_ADD;

            int result = tts.speak(
                    chunk,
                    queueMode,
                    params,
                    id
            );

            if (result == TextToSpeech.ERROR) {

                tts.stop();
                isReading = false;

                txtStatus.setText("Unable to start voice reading.");
                return;
            }
        }
    }

    // ---------------- SPLIT LONG TEXT ----------------

    private List<String> splitText(String text) {

        List<String> chunks = new ArrayList<>();

        String remaining = text.trim();

        while (remaining.length() > MAX_CHUNK_LENGTH) {

            int position = remaining.lastIndexOf(
                    ' ',
                    MAX_CHUNK_LENGTH
            );

            if (position < MAX_CHUNK_LENGTH / 2) {
                position = MAX_CHUNK_LENGTH;
            }

            chunks.add(
                    remaining.substring(0, position).trim()
            );

            remaining = remaining.substring(position).trim();
        }

        if (!remaining.isEmpty()) {
            chunks.add(remaining);
        }

        return chunks;
    }

    // ---------------- PERMISSION RESULT ----------------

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

    // ---------------- DESTROY ----------------

    @Override
    protected void onDestroy() {

        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }

        if (recognizer != null) {
            recognizer.close();
        }

        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
        }

        super.onDestroy();
    }
}
