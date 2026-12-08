package com.example.blindmateai;

import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.RecognitionListener;
import android.speech.tts.TextToSpeech;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.Locale;

public class DashboardActivity extends AppCompatActivity {

    private Button btnMic;
    private Button btnObjectDetection;
    private Button btnTextReader;
    private Button btnColorDetection;
    private Button btnVoiceAssistant;

    private TextView txtStatus;

    private TextToSpeech textToSpeech;
    private SpeechRecognizer speechRecognizer;

    private boolean ttsReady = false;
    private boolean isListening = false;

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

        textToSpeech = new TextToSpeech(
                this,
                status -> {
                    if (status == TextToSpeech.SUCCESS) {

                        int result = textToSpeech.setLanguage(Locale.US);

                        if (result != TextToSpeech.LANG_MISSING_DATA &&
                                result != TextToSpeech.LANG_NOT_SUPPORTED) {

                            ttsReady = true;
                            textToSpeech.setSpeechRate(0.9f);
                        }
                    }
                }
        );
    }

    private void initializeSpeechRecognizer() {

        if (SpeechRecognizer.isRecognitionAvailable(this)) {

            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);

            speechRecognizer.setRecognitionListener(new RecognitionListener() {

                @Override
                public void onReadyForSpeech(Bundle params) {
                    txtStatus.setText("Listening... Speak now");
                }

                @Override
                public void onBeginningOfSpeech() {
                    txtStatus.setText("Recognizing your voice...");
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
                    txtStatus.setText("Processing...");
                }

                @Override
                public void onError(int error) {

                    isListening = false;
                    txtStatus.setText("Couldn't recognize. Try again.");

                    Toast.makeText(
                            DashboardActivity.this,
                            "Please try speaking again",
                            Toast.LENGTH_SHORT
                    ).show();
                }

                @Override
                public void onResults(Bundle results) {

                    isListening = false;

                    ArrayList<String> matches =
                            results.getStringArrayList(
                                    SpeechRecognizer.RESULTS_RECOGNITION
                            );

                    if (matches != null && !matches.isEmpty()) {
                        handleVoiceCommand(matches.get(0).toLowerCase(Locale.ROOT));
                    }
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                }

                @Override
                public void onEvent(int eventType, Bundle params) {
                }
            });

        } else {
            Toast.makeText(
                    this,
                    "Speech recognition is not available on this device",
                    Toast.LENGTH_LONG
            ).show();
        }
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
            speak("Speech recognition is not available.");
            return;
        }

        if (isListening) {
            speechRecognizer.stopListening();
            isListening = false;
        }

        speak("Hello, I am BlindMate AI. How can I help you?");

        // Give the greeting a moment before starting recognition.
        btnMic.postDelayed(() -> {

            if (isFinishing() || isDestroyed()) {
                return;
            }

            startListening();

        }, 1800);
    }

    private void startListening() {

        if (speechRecognizer == null) {
            return;
        }

        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
        );

        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());

        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en");

        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);

        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);

        isListening = true;

        txtStatus.setText("Listening...");

        try {
            speechRecognizer.startListening(intent);
        } catch (Exception e) {
            isListening = false;
            txtStatus.setText("Unable to start listening");
            Toast.makeText(this, "Please try again", Toast.LENGTH_SHORT).show();
        }
    }

    private void handleVoiceCommand(String command) {

        txtStatus.setText("You said: " + command);

        if (command.contains("object") ||
                command.contains("detect") ||
                command.contains("objects")) {

            speak("Opening object detection");
            btnMic.postDelayed(this::openObjectDetection, 900);

        } else if (command.contains("text") ||
                command.contains("read") ||
                command.contains("reader")) {

            speak("Opening text reader");
            btnMic.postDelayed(this::openTextReader, 900);

        } else if (command.contains("color") ||
                command.contains("colour") ||
                command.contains("rang")) {

            speak("Opening color detection");
            btnMic.postDelayed(this::openColorDetection, 900);

        } else if (command.contains("hello") ||
                command.contains("hi")) {

            speak("Hello! How can I help you?");

        } else if (command.contains("help") ||
                command.contains("features")) {

            speak("You can use object detection, text reader, and color detection. Just say the feature name.");

        } else if (command.contains("stop")) {

            speak("Okay. I am ready for your next command.");

        } else {

            speak("Sorry, I did not understand. Please say object detection, text reader, or color detection.");
        }
    }

    private void openObjectDetection() {

        Intent intent = new Intent(
                DashboardActivity.this,
                ObjectDetectionActivity.class
        );

        startActivity(intent);
    }

    private void openTextReader() {

        Intent intent = new Intent(
                DashboardActivity.this,
                TextReaderActivity.class
        );

        startActivity(intent);
    }

    private void openColorDetection() {

        Intent intent = new Intent(
                DashboardActivity.this,
                ColorDetectionActivity.class
        );

        startActivity(intent);
    }

    private void speak(String message) {

        if (textToSpeech != null && ttsReady) {

            textToSpeech.speak(
                    message,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "BlindMateUtterance"
            );
        } else {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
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