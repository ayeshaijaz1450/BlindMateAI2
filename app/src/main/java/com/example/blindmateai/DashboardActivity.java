
package com.example.blindmateai;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.RecognitionListener;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.widget.Button;
import android.widget.Toast;
import android.content.Intent;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import java.util.ArrayList;
import java.util.Locale;

public class DashboardActivity extends AppCompatActivity {

    private SpeechRecognizer speechRecognizer;
    private TextToSpeech textToSpeech;
    private boolean busy = false;
    private boolean ttsReady = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dashboard);
        findViewById(R.id.btnObjectDetection).setOnClickListener(v -> {
            Intent intent = new Intent(
                    DashboardActivity.this,
                    ObjectDetectionActivity.class
            );
            startActivity(intent);
        });
        textToSpeech = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int result = textToSpeech.setLanguage(Locale.US);
                ttsReady = result != TextToSpeech.LANG_MISSING_DATA
                        && result != TextToSpeech.LANG_NOT_SUPPORTED;
            }
        });

        Button micButton = findViewById(R.id.btnMic);

        if (micButton != null) {
            micButton.setOnClickListener(v -> startListening());
        }

        if (SpeechRecognizer.isRecognitionAvailable(this)) {

            speechRecognizer =
                    SpeechRecognizer.createSpeechRecognizer(this);

            speechRecognizer.setRecognitionListener(
                    new RecognitionListener() {

                        @Override
                        public void onReadyForSpeech(Bundle params) {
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
                            busy = false;
                            speak("Sorry, I could not understand. Please try again.");
                        }

                        @Override
                        public void onResults(Bundle results) {

                            busy = false;

                            ArrayList<String> matches =
                                    results.getStringArrayList(
                                            SpeechRecognizer.RESULTS_RECOGNITION);

                            if (matches != null && !matches.isEmpty()) {
                                processCommand(matches.get(0));
                            } else {
                                speak("Please say that again.");
                            }
                        }

                        @Override
                        public void onPartialResults(Bundle results) {
                        }

                        @Override
                        public void onEvent(int eventType, Bundle params) {
                        }
                    });

        } else {
            Toast.makeText(this,
                    "Speech recognition is unavailable",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void startListening() {

        if (busy) return;

        if (speechRecognizer == null) {
            speak("Speech recognition is unavailable.");
            return;
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {

            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    101
            );
            return;
        }

        busy = true;

        Toast.makeText(this, "Listening...", Toast.LENGTH_SHORT).show();

        if (ttsReady) {
            textToSpeech.speak(
                    "I am listening. Please speak now.",
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "LISTENING"
            );

            textToSpeech.setOnUtteranceProgressListener(
                    new UtteranceProgressListener() {

                        @Override
                        public void onStart(String id) {
                        }

                        @Override
                        public void onDone(String id) {
                            if (id.equals("LISTENING")) {
                                runOnUiThread(() -> beginRecognition());
                            }
                        }

                        @Override
                        public void onError(String id) {
                            if (id.equals("LISTENING")) {
                                runOnUiThread(() -> beginRecognition());
                            }
                        }
                    });

        } else {
            beginRecognition();
        }
    }

    private void beginRecognition() {

        Intent intent = new Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH);

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);

        intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE,
                "en-US");

        intent.putExtra(
                RecognizerIntent.EXTRA_PROMPT,
                "Listening... Speak now");

        try {
            speechRecognizer.startListening(intent);
        } catch (Exception e) {
            busy = false;
            speak("Unable to start microphone.");
        }
    }

    private void processCommand(String message) {

        String command = message.toLowerCase(Locale.ROOT);

        if (command.contains("hello") || command.contains("hi")) {
            speak("Hello! I am BlindMate. How can I help you?");
        }
        else if (command.contains("object") ||
                command.contains("camera") ||
                command.contains("what is this")) {

            speak("Object Detection selected. This feature is coming soon.");
            Toast.makeText(this,
                    "Object Detection selected",
                    Toast.LENGTH_SHORT).show();
        }
        else if (command.contains("read") ||
                command.contains("text")) {

            speak("Text Reader selected. This feature is coming soon.");
            Toast.makeText(this,
                    "Text Reader selected",
                    Toast.LENGTH_SHORT).show();
        }
        else if (command.contains("currency") ||
                command.contains("money") ||
                command.contains("note")) {

            speak("Currency Recognition selected. This feature is coming soon.");
            Toast.makeText(this,
                    "Currency Recognition selected",
                    Toast.LENGTH_SHORT).show();
        }
        else if (command.contains("back") ||
                command.contains("go back")) {

            speak("Going back.");
            finish();
        }
        else {
            speak("I heard you say: " + message);
        }
    }

    private void speak(String message) {

        if (textToSpeech != null && ttsReady) {
            textToSpeech.speak(
                    message,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "BlindMateReply"
            );
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {

        super.onRequestPermissionsResult(
                requestCode, permissions, grantResults);

        if (requestCode == 101 &&
                grantResults.length > 0 &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED) {

            startListening();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (speechRecognizer != null) {
            speechRecognizer.destroy();
        }

        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
        }
    }
}
