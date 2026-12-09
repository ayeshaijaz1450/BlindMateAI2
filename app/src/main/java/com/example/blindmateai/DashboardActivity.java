package com.example.blindmateai;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.Locale;

public class DashboardActivity extends AppCompatActivity {

    private static final int MICROPHONE_PERMISSION_CODE = 101;

    private Button btnMic;
    private Button btnObjectDetection;
    private Button btnTextReader;
    private Button btnColorDetection;
    private Button btnVoiceAssistant;

    private TextView txtStatus;

    private TextToSpeech textToSpeech;
    private SpeechRecognizer speechRecognizer;
    private Intent speechIntent;

    private boolean ttsReady = false;
    private boolean isListening = false;

    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dashboard);

        initializeViews();
        initializeTextToSpeech();
        initializeSpeechRecognizer();
        setupClickListeners();
    }

    private void initializeViews() {

        btnMic = findViewById(R.id.btnMic);

        btnObjectDetection = findViewById(R.id.btnObjectDetection);
        btnTextReader = findViewById(R.id.btnTextReader);
        btnColorDetection = findViewById(R.id.btnColorDetection);
        btnVoiceAssistant = findViewById(R.id.btnVoiceAssistant);

        txtStatus = findViewById(R.id.txtStatus);
    }

    private void initializeTextToSpeech() {

        textToSpeech = new TextToSpeech(this, status -> {

            if (status == TextToSpeech.SUCCESS) {

                int result = textToSpeech.setLanguage(Locale.US);

                if (result != TextToSpeech.LANG_MISSING_DATA &&
                        result != TextToSpeech.LANG_NOT_SUPPORTED) {

                    ttsReady = true;
                    textToSpeech.setSpeechRate(0.9f);

                    textToSpeech.setOnUtteranceProgressListener(
                            new UtteranceProgressListener() {

                                @Override
                                public void onStart(String utteranceId) {
                                }

                                @Override
                                public void onDone(String utteranceId) {

                                    if ("greeting".equals(utteranceId)) {

                                        runOnUiThread(() -> {

                                            if (!isFinishing() && !isDestroyed()) {
                                                startListening();
                                            }
                                        });
                                    }
                                }

                                @Override
                                public void onError(String utteranceId) {

                                    if ("greeting".equals(utteranceId)) {

                                        runOnUiThread(() -> {

                                            if (!isFinishing() && !isDestroyed()) {
                                                startListening();
                                            }
                                        });
                                    }
                                }
                            }
                    );
                }
            }
        });
    }

    private void initializeSpeechRecognizer() {

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {

            Toast.makeText(
                    this,
                    "Speech recognition is not available on this device",
                    Toast.LENGTH_LONG
            ).show();

            return;
        }

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);

        speechIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);

        speechIntent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
        );

        speechIntent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE,
                Locale.getDefault()
        );

        speechIntent.putExtra(
                RecognizerIntent.EXTRA_MAX_RESULTS,
                3
        );

        speechIntent.putExtra(
                RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                false
        );

        speechRecognizer.setRecognitionListener(new RecognitionListener() {

            @Override
            public void onReadyForSpeech(Bundle params) {

                isListening = true;
                runOnUiThread(() -> txtStatus.setText("Listening... Speak now"));
            }

            @Override
            public void onBeginningOfSpeech() {

                runOnUiThread(() -> txtStatus.setText("Hearing your voice..."));
            }

            @Override
            public void onRmsChanged(float rmsdB) {
            }

            @Override
            public void onBufferReceived(byte[] buffer) {
            }

            @Override
            public void onEndOfSpeech() {

                isListening = false;
                runOnUiThread(() -> txtStatus.setText("Processing your command..."));
            }

            @Override
            public void onError(int error) {

                isListening = false;

                runOnUiThread(() -> {

                    if (error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {

                        txtStatus.setText("Didn't hear anything. Tap mic and try again.");

                    } else {

                        txtStatus.setText("Voice recognition error. Please try again.");
                    }
                });
            }

            @Override
            public void onResults(Bundle results) {

                isListening = false;

                ArrayList<String> matches =
                        results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);

                if (matches != null && !matches.isEmpty()) {

                    String command = matches.get(0).toLowerCase(Locale.ROOT).trim();

                    handleVoiceCommand(command);

                } else {

                    txtStatus.setText("No command detected. Please try again.");
                }
            }

            @Override
            public void onPartialResults(Bundle partialResults) {
            }

            @Override
            public void onEvent(int eventType, Bundle params) {
            }
        });
    }

    private void setupClickListeners() {

        btnMic.setOnClickListener(v -> startVoiceAssistant());

        btnObjectDetection.setOnClickListener(v -> openObjectDetection());

        btnTextReader.setOnClickListener(v -> openTextReader());

        btnColorDetection.setOnClickListener(v -> openColorDetection());

        btnVoiceAssistant.setOnClickListener(v -> startVoiceAssistant());
    }

    private void startVoiceAssistant() {

        if (speechRecognizer == null) {

            txtStatus.setText("Speech recognition unavailable");
            return;
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    MICROPHONE_PERMISSION_CODE
            );

            return;
        }

        if (isListening) {
            speechRecognizer.cancel();
            isListening = false;
        }

        txtStatus.setText("Starting voice assistant...");

        if (textToSpeech != null && ttsReady) {

            textToSpeech.speak(
                    "Hello, I am BlindMate AI. How can I help you?",
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "greeting"
            );

        } else {

            txtStatus.setText("Listening... Speak now");

            handler.postDelayed(() -> {

                if (!isFinishing() && !isDestroyed()) {
                    startListening();
                }

            }, 1000);
        }
    }

    private void startListening() {

        if (speechRecognizer == null) {
            txtStatus.setText("Speech recognition unavailable");
            return;
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    MICROPHONE_PERMISSION_CODE
            );

            return;
        }

        try {

            isListening = false;
            speechRecognizer.startListening(speechIntent);

            txtStatus.setText("Listening... Speak now");

        } catch (Exception e) {

            isListening = false;
            txtStatus.setText("Unable to start listening. Try again.");
        }
    }

    private void handleVoiceCommand(String command) {

        txtStatus.setText("You said: " + command);

        // COLOR DETECTION FIRST
        if (command.contains("color") ||
                command.contains("colour") ||
                command.contains("rang")) {

            speak("Opening color detection");

            handler.postDelayed(() -> openColorDetection(), 1000);
        }

        // TEXT READER
        else if (command.contains("text") ||
                command.contains("read") ||
                command.contains("reader")) {

            speak("Opening text reader");

            handler.postDelayed(() -> openTextReader(), 1000);
        }

        // OBJECT DETECTION
        else if (command.contains("object") ||
                command.contains("objects") ||
                command.contains("detect object") ||
                command.equals("detect")) {

            speak("Opening object detection");

            handler.postDelayed(() -> openObjectDetection(), 1000);
        }

        // GREETING
        else if (command.contains("hello") ||
                command.contains("hi")) {

            speak("Hello! I am here to help you.");
        }

        // HELP
        else if (command.contains("help") ||
                command.contains("features")) {

            speak("You can say Object Detection, Text Reader, or Color Detection.");
        }

        // STOP
        else if (command.contains("stop") ||
                command.contains("exit")) {

            speak("Voice assistant stopped.");
            txtStatus.setText("Voice assistant stopped");
        }

        else {

            speak("Sorry, I did not understand. Please try again.");

            txtStatus.setText("Command not recognized. Try again.");
        }
    }

    private void openObjectDetection() {

        startActivity(new Intent(
                DashboardActivity.this,
                ObjectDetectionActivity.class
        ));
    }

    private void openTextReader() {

        startActivity(new Intent(
                DashboardActivity.this,
                TextReaderActivity.class
        ));
    }

    private void openColorDetection() {

        startActivity(new Intent(
                DashboardActivity.this,
                ColorDetectionActivity.class
        ));
    }

    private void speak(String message) {

        if (textToSpeech != null && ttsReady) {

            textToSpeech.speak(
                    message,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "BlindMateResponse"
            );
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {

        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == MICROPHONE_PERMISSION_CODE) {

            if (grantResults.length > 0 &&
                    grantResults[0] == PackageManager.PERMISSION_GRANTED) {

                startVoiceAssistant();

            } else {

                txtStatus.setText("Microphone permission is required");

                Toast.makeText(
                        this,
                        "Please allow microphone permission",
                        Toast.LENGTH_LONG
                ).show();
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();

        if (speechRecognizer != null && isListening) {
            speechRecognizer.cancel();
            isListening = false;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        handler.removeCallbacksAndMessages(null);

        if (speechRecognizer != null) {
            speechRecognizer.destroy();
            speechRecognizer = null;
        }

        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
        }
    }
}
