package app.ammy.assistant;

import android.app.KeyguardManager;
import android.app.Notification;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.ArrayList;
import java.util.Locale;

public final class ListenerService extends Service implements RecognitionListener {
    static boolean running;
    static String status = "Microphone off";
    private static final String STOP = "app.ammy.assistant.STOP";
    private static final String CHANNEL = "ammy_microphone";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable begin = this::listen;
    private final Runnable recover = this::recoverRecognizer;
    private final Runnable speechTimeout = this::resumeAfterSpeech;
    private SpeechRecognizer recognizer;
    private TextToSpeech voice;
    private boolean voiceReady;
    private long commandUntil;
    private int errors;
    private PowerManager.WakeLock wakeLock;
    private boolean receiverRegistered;
    private String deferredCommand;
    private boolean dictating;
    private final Runnable dictationTimeout = this::endDictation;
    private final Runnable expireRequest = () -> {
        deferredCommand = null;
        if (running) update("Listening for “Hey AMMY”");
    };
    private final BroadcastReceiver unlocked = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!running || deferredCommand == null || !Intent.ACTION_USER_PRESENT.equals(intent.getAction())) return;
            String command = deferredCommand;
            clearDeferred();
            String response = runPhoneCommand(command);
            update(response == null ? "Request opened" : "Last response: " + response);
        }
    };

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (running) return START_NOT_STICKY;
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL, "AMMY microphone", NotificationManager.IMPORTANCE_LOW));
        try {
            startForeground(1, notification("Starting on-device listening"), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } catch (RuntimeException error) {
            status = "Open AMMY and allow microphone access before starting.";
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            status = "On-device speech recognition is unavailable on this phone.";
            stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
        registerReceiver(unlocked, new IntentFilter(Intent.ACTION_USER_PRESENT), Context.RECEIVER_NOT_EXPORTED);
        receiverRegistered = true;
        wakeLock = getSystemService(PowerManager.class)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AMMY:Listening");
        wakeLock.acquire();
        voice = new TextToSpeech(this, result -> handler.post(() -> {
            if (!running || voice == null || result != TextToSpeech.SUCCESS) return;
            voiceReady = voice.setLanguage(Locale.forLanguageTag("en-IN")) >= 0
                || voice.setLanguage(Locale.US) >= 0;
            voice.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { handler.post(ListenerService.this::resumeAfterSpeech); }
                @Override public void onError(String id) { handler.post(ListenerService.this::resumeAfterSpeech); }
            });
        }));
        schedule(0);
        return START_NOT_STICKY;
    }

    private Notification notification(String message) {
        int immutable = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent settings = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), immutable);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, ListenerService.class).setAction(STOP), immutable);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ammy)
            .setContentTitle("AMMY").setContentText(message.startsWith("Last response:") ? "Voice service running" : message)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(settings)
            .setOngoing(true).setOnlyAlertOnce(true)
            .addAction(new Notification.Action.Builder(null, "Stop listening", stop).build()).build();
    }

    private void update(String message) {
        if (message.equals(status)) return;
        status = message;
        getSystemService(NotificationManager.class).notify(1, notification(message));
    }

    private Intent recognitionRequest() {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 4)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
    }

    private void listen() {
        if (!running) return;
        try {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
                recognizer.setRecognitionListener(this);
            }
            update(deferredCommand != null ? "Unlock to open your request"
                : dictating ? "Dictating into the selected field" : SystemClock.elapsedRealtime() < commandUntil
                ? "Say your command" : "Listening for “Hey AMMY”");
            handler.postDelayed(recover, 18000);
            recognizer.startListening(recognitionRequest());
        } catch (RuntimeException error) {
            status = "AMMY couldn't start on-device speech recognition.";
            stopSelf();
        }
    }

    private void recoverRecognizer() {
        if (recognizer != null) recognizer.destroy();
        recognizer = null;
        schedule(500);
    }

    private void schedule(long delay) {
        handler.removeCallbacks(begin);
        handler.removeCallbacks(recover);
        if (running) handler.postDelayed(begin, delay);
    }

    @Override public void onResults(Bundle result) {
        handler.removeCallbacks(recover);
        if (!running) return;
        errors = 0;
        ArrayList<String> options = result.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (options == null || options.isEmpty()) {
            schedule(350);
            return;
        }

        String command = null;
        for (String option : options) {
            if (option == null) continue;
            command = Commands.afterWake(option);
            if (command != null) break;
        }
        if (command == null && dictating) {
            String words = options.get(0);
            if (words == null || words.isBlank()) {
                schedule(350);
                return;
            }
            if (Commands.normalize(words).equals("stop dictation")) {
                endDictation();
            } else {
                PhoneControls controls = PhoneControls.active;
                try {
                    if (getSystemService(KeyguardManager.class).isKeyguardLocked()
                            || controls == null || !controls.continueDictation(words.strip())) {
                        endDictation();
                    } else {
                        renewDictation();
                    }
                } catch (RuntimeException error) {
                    endDictation();
                }
            }
            schedule(350);
            return;
        }
        if (command == null && SystemClock.elapsedRealtime() < commandUntil) command = options.get(0);
        if (command == null) {
            schedule(350);
            return;
        }

        if (dictating) endDictation();
        if (Commands.normalize(command).isEmpty()) {
            commandUntil = SystemClock.elapsedRealtime() + 9000;
            schedule(350);
            return;
        }
        commandUntil = 0;
        if (Commands.normalize(command).equals("stop listening")) {
            status = "Microphone off";
            stopSelf();
            return;
        }
        String response = execute(command);
        if (response == null) {
            schedule(400);
            return;
        }

        update("Last response: " + response);
        if (!voiceReady || voice.speak(response, TextToSpeech.QUEUE_FLUSH, null, "reply") != TextToSpeech.SUCCESS) {
            status = "Voice unavailable. Check Android text-to-speech settings. " + response;
            schedule(7000);
        } else {
            handler.postDelayed(speechTimeout, 30000);
        }
    }

    private String execute(String command) {
        String normalized = Commands.normalize(command);
        if (normalized.equals("test your voice") || normalized.equals("test voice")) {
            return "Hi, I’m AMMY. You can hear my voice.";
        }
        if (normalized.equals("battery level") || normalized.equals("what is my battery level")) {
            int level = getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            return level >= 0 && level <= 100 ? "Battery is " + level + " percent." : "Battery level is unavailable.";
        }
        if (normalized.equals("what time is it") || normalized.equals("time")) {
            return "It is " + android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date()) + ".";
        }
        if (!getSystemService(KeyguardManager.class).isKeyguardLocked()) {
            clearDeferred();
            if (normalized.equals("start dictation")) {
                PhoneControls controls = PhoneControls.active;
                if (controls == null || !controls.startDictation()) return "Select an editable text field first.";
                dictating = true;
                renewDictation();
                return "Dictation started. Say stop dictation when you're done.";
            }
            if (normalized.equals("stop dictation")) return "Dictation is off.";
            return runPhoneCommand(command);
        }
        String pending = Commands.payload(command, "open|google search for|google search|search google for|search google|google");
        if (pending != null && !pending.isBlank()) {
            deferredCommand = command;
            handler.removeCallbacks(expireRequest);
            handler.postDelayed(expireRequest, 60000);
            return "Unlock within one minute to open your request.";
        }
        return "Unlock your phone before using the screen or typing.";
    }

    private void renewDictation() {
        handler.removeCallbacks(dictationTimeout);
        handler.postDelayed(dictationTimeout, 60000);
    }

    private void endDictation() {
        dictating = false;
        handler.removeCallbacks(dictationTimeout);
        if (PhoneControls.active != null) PhoneControls.active.stopDictation();
    }

    private void clearDeferred() {
        deferredCommand = null;
        handler.removeCallbacks(expireRequest);
    }

    private String runPhoneCommand(String command) {
        try {
            return PhoneControls.active == null
                ? "Enable AMMY phone controls in Accessibility settings."
                : PhoneControls.active.execute(command);
        } catch (RuntimeException error) {
            return "Android couldn't complete that command.";
        }
    }

    private void resumeAfterSpeech() {
        if (!running) return;
        handler.removeCallbacks(speechTimeout);
        if (voice != null) voice.stop();
        schedule(500);
    }

    @Override public void onError(int error) {
        handler.removeCallbacks(recover);
        if (!running) return;
        switch (error) {
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                status = "Microphone access was denied.";
                stopSelf();
            }
            case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                try { recognizer.triggerModelDownload(recognitionRequest()); }
                catch (RuntimeException ignored) {}
                status = "English (US) speech model is missing. Give Android time to download it, then try again.";
                stopSelf();
            }
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> {
                status = "This speech service doesn't support the English (US) model.";
                stopSelf();
            }
            case SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                errors = 0;
                schedule(350);
            }
            default -> {
                if (++errors >= 6) {
                    status = "Speech recognition stopped responding. Tap Start listening to retry.";
                    stopSelf();
                } else {
                    handler.postDelayed(recover, errors * 600L);
                }
            }
        }
    }

    @Override public void onDestroy() {
        running = false;
        endDictation();
        if (status.startsWith("Dictating") || status.startsWith("Unlock") || status.startsWith("Listening") || status.startsWith("Say") || status.startsWith("Last response")) {
            status = "Microphone off";
        }
        handler.removeCallbacksAndMessages(null);
        if (receiverRegistered) unregisterReceiver(unlocked);
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        if (recognizer != null) recognizer.destroy();
        if (voice != null) voice.shutdown();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override public void onReadyForSpeech(Bundle params) {}
    @Override public void onBeginningOfSpeech() {}
    @Override public void onRmsChanged(float rms) {}
    @Override public void onBufferReceived(byte[] buffer) {}
    @Override public void onEndOfSpeech() {}
    @Override public void onPartialResults(Bundle partial) {}
    @Override public void onEvent(int type, Bundle params) {}
}
