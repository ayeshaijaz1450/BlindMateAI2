package com.example.blindmateai;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.File;
import java.util.Locale;

public class TextReaderActivity extends AppCompatActivity {

    private static final int CAMERA_PERMISSION_CODE = 201;

    private PreviewView cameraPreview;
    private TextView txtRecognizedText;
    private Button btnCapture;
    private Button btnBack;

    private ImageCapture imageCapture;
    private TextRecognizer textRecognizer;
    private TextToSpeech tts;

    private boolean ttsReady = false;
    private boolean isCapturing = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_text_reader);

        cameraPreview = findViewById(R.id.cameraPreview);
        txtRecognizedText = findViewById(R.id.txtRecognizedText);
        btnCapture = findViewById(R.id.btnCapture);
        btnBack = findViewById(R.id.btnBack);

        textRecognizer = TextRecognition.getClient(
                TextRecognizerOptions.DEFAULT_OPTIONS
        );

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int result = tts.setLanguage(Locale.US);

                ttsReady =
                        result != TextToSpeech.LANG_MISSING_DATA
                                && result != TextToSpeech.LANG_NOT_SUPPORTED;
            }
        });

        btnBack.setOnClickListener(v -> finish());

        btnCapture.setOnClickListener(v -> captureImage());

        txtRecognizedText.setText(
                "Text Reader ready. Place a page in front of the camera."
        );

        checkCameraPermission();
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

                ProcessCameraProvider cameraProvider = future.get();

                Preview preview = new Preview.Builder().build();

                preview.setSurfaceProvider(
                        cameraPreview.getSurfaceProvider()
                );

                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(
                                ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                        )
                        .build();

                cameraProvider.unbindAll();

                cameraProvider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageCapture
                );

                txtRecognizedText.setText(
                        "Camera ready. Capture a page to read its text."
                );

            } catch (Exception e) {

                txtRecognizedText.setText(
                        "Camera error: " + e.getMessage()
                );
            }

        }, ContextCompat.getMainExecutor(this));
    }

    private void captureImage() {

        if (imageCapture == null) {
            Toast.makeText(
                    this,
                    "Camera is not ready.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        if (isCapturing) {
            return;
        }

        isCapturing = true;

        btnCapture.setEnabled(false);
        btnCapture.setText("Reading...");

        txtRecognizedText.setText(
                "Capturing image. Please wait..."
        );

        File photoFile = new File(
                getCacheDir(),
                "text_reader_photo.jpg"
        );

        ImageCapture.OutputFileOptions outputOptions =
                new ImageCapture.OutputFileOptions.Builder(photoFile)
                        .build();

        imageCapture.takePicture(
                outputOptions,
                ContextCompat.getMainExecutor(this),

                new ImageCapture.OnImageSavedCallback() {

                    @Override
                    public void onImageSaved(
                            @NonNull ImageCapture.OutputFileResults result
                    ) {

                        readTextFromImage(photoFile);
                    }

                    @Override
                    public void onError(
                            @NonNull ImageCaptureException exception
                    ) {

                        txtRecognizedText.setText(
                                "Photo capture failed. Please try again."
                        );

                        speak("Sorry, photo capture failed.");

                        resetButton();
                    }
                }
        );
    }

    private void readTextFromImage(File photoFile) {

        try {

            InputImage image = InputImage.fromFilePath(
                    this,
                    android.net.Uri.fromFile(photoFile)
            );

            textRecognizer.process(image)

                    .addOnSuccessListener(text -> {

                        String recognizedText = text.getText();

                        if (recognizedText == null
                                || recognizedText.trim().isEmpty()) {

                            txtRecognizedText.setText(
                                    "No text found. Please capture a clearer image."
                            );

                            speak("Sorry, I could not find any text.");

                        } else {

                            txtRecognizedText.setText(
                                    recognizedText
                            );

                            speak(recognizedText);
                        }

                        resetButton();
                    })

                    .addOnFailureListener(e -> {

                        txtRecognizedText.setText(
                                "Text recognition failed: " + e.getMessage()
                        );

                        speak("Sorry, I could not read this text.");

                        resetButton();
                    });

        } catch (Exception e) {

            txtRecognizedText.setText(
                    "Error: " + e.getMessage()
            );

            resetButton();
        }
    }

    private void speak(String message) {

        if (tts != null && ttsReady) {

            tts.speak(
                    message,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "text_reader_speech"
            );
        }
    }

    private void resetButton() {

        isCapturing = false;

        btnCapture.setEnabled(true);
        btnCapture.setText("Capture & Read Text");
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

        if (textRecognizer != null) {
            textRecognizer.close();
        }

        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }

        super.onDestroy();
    }
}
