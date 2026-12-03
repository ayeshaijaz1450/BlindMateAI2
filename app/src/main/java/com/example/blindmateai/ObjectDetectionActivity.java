package com.example.blindmateai;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.net.Uri;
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
import com.google.mlkit.vision.objects.DetectedObject;
import com.google.mlkit.vision.objects.ObjectDetection;
import com.google.mlkit.vision.objects.ObjectDetector;
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;

public class ObjectDetectionActivity extends AppCompatActivity {

    private static final int CAMERA_PERMISSION_CODE = 100;

    private PreviewView cameraPreview;
    private TextView txtDetectionResult;
    private Button btnCapture;
    private ImageCapture imageCapture;

    private ObjectDetector objectDetector;
    private TextToSpeech textToSpeech;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_object_detection);

        cameraPreview = findViewById(R.id.cameraPreview);
        txtDetectionResult = findViewById(R.id.txtDetectionResult);
        btnCapture = findViewById(R.id.btnCapture);
        Button btnBack = findViewById(R.id.btnBack);

        textToSpeech = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                textToSpeech.setLanguage(Locale.US);
            }
        });

        ObjectDetectorOptions options =
                new ObjectDetectorOptions.Builder()
                        .setDetectorMode(
                                ObjectDetectorOptions.SINGLE_IMAGE_MODE)
                        .enableMultipleObjects()
                        .enableClassification()
                        .build();

        objectDetector = ObjectDetection.getClient(options);

        btnCapture.setOnClickListener(v -> captureImage());

        btnBack.setOnClickListener(v -> finish());

        checkCameraPermission();
    }

    private void checkCameraPermission() {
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

                preview.setSurfaceProvider(
                        cameraPreview.getSurfaceProvider()
                );

                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(
                                ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build();

                CameraSelector cameraSelector =
                        CameraSelector.DEFAULT_BACK_CAMERA;

                cameraProvider.unbindAll();

                cameraProvider.bindToLifecycle(
                        this,
                        cameraSelector,
                        preview,
                        imageCapture
                );

            } catch (ExecutionException | InterruptedException e) {
                Toast.makeText(
                        this,
                        "Camera could not start",
                        Toast.LENGTH_SHORT
                ).show();
            }

        }, ContextCompat.getMainExecutor(this));
    }

    private void captureImage() {

        if (imageCapture == null) {
            Toast.makeText(
                    this,
                    "Camera is not ready",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        txtDetectionResult.setText("Capturing image...");

        File photoFile = new File(
                getCacheDir(),
                "blindmate_object.jpg"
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
                            @NonNull ImageCapture.OutputFileResults outputFileResults) {

                        detectObjects(photoFile);
                    }

                    @Override
                    public void onError(
                            @NonNull ImageCaptureException exception) {

                        txtDetectionResult.setText(
                                "Could not capture image. Please try again."
                        );
                    }
                }
        );
    }

    private void detectObjects(File photoFile) {

        try {
            InputImage image = InputImage.fromFilePath(
                    this,
                    Uri.fromFile(photoFile)
            );

            txtDetectionResult.setText("Detecting objects...");

            objectDetector.process(image)
                    .addOnSuccessListener(objects -> showResults(objects))
                    .addOnFailureListener(e -> {
                        txtDetectionResult.setText(
                                "Detection failed. Please try again."
                        );
                        speak("Sorry, object detection failed.");
                    });

        } catch (Exception e) {
            txtDetectionResult.setText("Unable to process image.");
        }
    }

    private void showResults(List<DetectedObject> objects) {

        if (objects.isEmpty()) {
            txtDetectionResult.setText(
                    "No objects detected. Try another picture."
            );
            speak("No objects detected.");
            return;
        }

        StringBuilder result = new StringBuilder();
        result.append("Detected Objects:\n");

        StringBuilder spokenResult = new StringBuilder();
        spokenResult.append("I detected ");

        for (int i = 0; i < objects.size(); i++) {

            DetectedObject object = objects.get(i);

            String objectName = "Unknown object";
            float confidence = 0;

            if (!object.getLabels().isEmpty()) {
                DetectedObject.Label label =
                        object.getLabels().get(0);

                objectName = label.getText();
                confidence = label.getConfidence() * 100;
            }

            result.append("• ")
                    .append(objectName)
                    .append(" (")
                    .append(String.format(Locale.US, "%.0f", confidence))
                    .append("% confidence)");

            if (i < objects.size() - 1) {
                result.append("\n");
                spokenResult.append(objectName).append(", ");
            } else {
                spokenResult.append(objectName).append(".");
            }
        }

        txtDetectionResult.setText(result.toString());
        speak(spokenResult.toString());
    }

    private void speak(String message) {
        if (textToSpeech != null) {
            textToSpeech.speak(
                    message,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "BlindMateDetection"
            );
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            @NonNull String[] permissions,
            @NonNull int[] grantResults) {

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
                        "Camera permission is required",
                        Toast.LENGTH_LONG
                ).show();
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (objectDetector != null) {
            objectDetector.close();
        }

        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
        }
    }
}
