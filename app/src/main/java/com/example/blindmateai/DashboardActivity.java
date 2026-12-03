
package com.example.blindmateai;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Locale;

public class DashboardActivity extends AppCompatActivity {

    private Button btnMic;
    private LinearLayout btnObjectDetection;
    private LinearLayout btnTextReader;
    private LinearLayout btnCurrency;
    private LinearLayout btnVoiceAssistant;

    private SpeechRecognizer speechRecognizer;
    private TextToSpeech textToSpeech;

    private boolean ttsReady = false;

    private static final int AUDIO_PERMISSION_CODE = 101;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dashboard);

        btnMic = findViewById(R.id.btnMic);
        btnObjectDetection = findViewById(R.id.btnObjectDetection);
        btnTextReader = findViewById(R.id.btnTextReader);
        btnCurrency = findViewById(R.id.btnCurrency);
        btnVoiceAssistant = findViewById(R.id.btnVoiceAssistant);

        // Initialize Text To Speech
        textToSpeech = new TextToSpeech(this, status -> {

            if (status == TextToSpeech.SUCCESS) {

                int result = textToSpeech.setLanguage(Locale.US);

                if (result != TextToSpeech.LANG_MISSING_DATA
                        && result != TextToSpeech.LANG_NOT_SUPPORTED) {

                    ttsReady = true;
                }
            }
        });

        // Microphone button
        btnMic.setOnClickListener(v ->
                startAssistantConversation());

        // Voice assistant card
        btnVoiceAssistant.setOnClickListener(v ->
                startAssistantConversation());

        // Object detection card
        btnObjectDetection.setOnClickListener(v ->
                openObjectDetection());

        // Text reader card
        btnTextReader.setOnClickListener(v ->
                speak("Text reader feature is coming soon."));

        // Currency reader card
        btnCurrency.setOnClickListener(v ->
                speak("Pakistani currency reader feature is coming soon."));
    }

    // Start complete assistant conversation
    private void startAssistantConversation() {

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
        ) != PackageManager.PERMISSION_GRANTED) {

            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    AUDIO_PERMISSION_CODE
            );

            return;
        }

        if (!ttsReady) {

            Toast.makeText(
                    this,
                    "Voice assistant is starting. Please try again.",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        if (speechRecognizer != null) {
            speechRecognizer.cancel();
        }

        // Greeting and listening sequence
        textToSpeech.setOnUtteranceProgressListener(
                new UtteranceProgressListener() {

                    @Override
                    public void onStart(String utteranceId) {
                    }

                    @Override
                    public void onDone(String utteranceId) {

                        runOnUiThread(() -> {

                            if (isFinishing()) {
                                return;
                            }

                            if ("GREETING".equals(utteranceId)) {

                                speakWithId(
                                        "Please say something.",
                                        "PROMPT"
                                );

                            } else if ("PROMPT".equals(utteranceId)) {

                                startVoiceRecognition();
                            }
                        });
                    }

                    @Override
                    public void onError(String utteranceId) {

                        runOnUiThread(() -> {

                            if ("PROMPT".equals(utteranceId)) {
                                startVoiceRecognition();
                            }
                        });
                    }
                });

        speakWithId(
                "Hello! I am BlindMate AI. How can I help you?",
                "GREETING"
        );
    }

    // Speak a message with an ID
    private void speakWithId(String message, String id) {

        if (textToSpeech != null && ttsReady) {

            textToSpeech.speak(
                    message,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    id
            );
        }
    }

    // Start microphone recognition
    private void startVoiceRecognition() {

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {

            speak("Speech recognition is not available on this device.");
            return;
        }

        try {

            if (speechRecognizer != null) {
                speechRecognizer.destroy();
            }

            speechRecognizer =
                    SpeechRecognizer.createSpeechRecognizer(this);

            speechRecognizer.setRecognitionListener(
                    new RecognitionListener() {

                        @Override
                        public void onReadyForSpeech(Bundle params) {

                            Toast.makeText(
                                    DashboardActivity.this,
                                    "Listening... Speak now",
                                    Toast.LENGTH_SHORT
                            ).show();
                        }

                        @Override
                        public void onBeginningOfSpeech() {
                        }

                        @Override
                        public void onRmsChanged(float rmsdB) {
                        }

                        @Override
                        public void onBufferReceived(byte[] buffer) {
                        }

                        @Override
                        public void onEndOfSpeech() {
                        }

                        @Override
                        public void onError(int error) {

                            String message;

                            switch (error) {

                                case SpeechRecognizer.ERROR_NETWORK:
                                case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                                    message = "Please check your internet connection.";
                                    break;

                                case SpeechRecognizer.ERROR_NO_MATCH:
                                case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                                    message = "I could not hear you. Please try again.";
                                    break;

                                case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                                    message = "Microphone permission is required.";
                                    break;

                                default:
                                    message = "Sorry, please try speaking again.";
                                    break;
                            }

                            speak(message);
                        }

                        @Override
                        public void onResults(Bundle results) {

                            ArrayList<String> matches =
                                    results.getStringArrayList(
                                            SpeechRecognizer.RESULTS_RECOGNITION
                                    );

                            if (matches != null && !matches.isEmpty()) {

                                processCommand(matches.get(0));

                            } else {

                                speak("Please repeat your command.");
                            }
                        }

                        @Override
                        public void onPartialResults(Bundle partialResults) {
                        }

                        @Override
                        public void onEvent(int eventType, Bundle params) {
                        }
                    });

            Intent speechIntent = new Intent(
                    RecognizerIntent.ACTION_RECOGNIZE_SPEECH
            );

            speechIntent.putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            );

            // English voice recognition
            speechIntent.putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE,
                    "en-US"
            );

            speechIntent.putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,
                    "en-US"
            );

            speechIntent.putExtra(
                    RecognizerIntent.EXTRA_MAX_RESULTS,
                    5
            );

            speechIntent.putExtra(
                    RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                    false
            );

            speechIntent.putExtra(
                    RecognizerIntent.EXTRA_PROMPT,
                    "Please say something"
            );

            speechRecognizer.startListening(speechIntent);

        } catch (Exception e) {

            speak("Unable to start microphone. Please try again.");

            Toast.makeText(
                    this,
                    e.getMessage(),
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    // Understand user commands
    private void processCommand(String command) {

        if (command == null || command.trim().isEmpty()) {

            speak("Please repeat your command.");
            return;
        }

        String text = command.toLowerCase(Locale.ROOT).trim();

        Toast.makeText(
                this,
                "You said: " + command,
                Toast.LENGTH_LONG
        ).show();

        // Object detection
        if (text.contains("object")
                || text.contains("camera")
                || text.contains("identify")
                || text.contains("detect")
                || text.contains("what is this")
                || text.contains("describe")
                || text.contains("camera kholo")
                || text.contains("cheez pehchano")) {

            openObjectDetection();
        }

        // Text reader
        else if (text.contains("read")
                || text.contains("text")
                || text.contains("document")
                || text.contains("parho")) {

            speak("Text reader feature is coming soon.");
        }

        // Currency reader
        else if (text.contains("currency")
                || text.contains("money")
                || text.contains("rupee")
                || text.contains("note")
                || text.contains("paisa")) {

            speak("Pakistani currency reader feature is coming soon.");
        }

        // Help
        else if (text.contains("help")
                || text.contains("madad")) {

            speak("You can ask me to open camera, read text, or recognize currency.");
        }

        // Unknown command
        else {

            speak("Sorry, I did not understand. Please try again.");
        }
    }

    // Open object detection screen
    private void openObjectDetection() {

        Intent intent = new Intent(
                DashboardActivity.this,
                ObjectDetectionActivity.class
        );

        startActivity(intent);
    }

    // Text to speech
    private void speak(String message) {

        if (textToSpeech != null && ttsReady) {

            textToSpeech.speak(
                    message,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "BlindMateSpeech"
            );
        }
    }

    // Microphone permission result
    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults
    ) {

        super.onRequestPermissionsResult(
                requestCode,
                permissions,
                grantResults
        );

        if (requestCode == AUDIO_PERMISSION_CODE) {

            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {

                startAssistantConversation();

            } else {

                Toast.makeText(
                        this,
                        "Microphone permission is required.",
                        Toast.LENGTH_LONG
                ).show();
            }
        }
    }

    // Cleanup
    @Override
    protected void onDestroy() {

        if (speechRecognizer != null) {

            speechRecognizer.cancel();
            speechRecognizer.destroy();
            speechRecognizer = null;
        }

        if (textToSpeech != null) {

            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
        }

        super.onDestroy();
    }
}
