package app.ammy.assistant;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Path;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;
import java.util.LinkedHashSet;

public final class PhoneControls extends AccessibilityService {
    static PhoneControls active;
    private AccessibilityNodeInfo dictationField;
    private List<SearchChoice> searchChoices = List.of();
    private long choicesUntil;

    private record SearchChoice(String label, AccessibilityNodeInfo node) {}

    boolean startDictation() {
        dictationField = focusedTextField();
        return dictationField != null;
    }

    void stopDictation() { dictationField = null; }

    boolean continueDictation(String text) {
        AccessibilityNodeInfo field = focusedTextField();
        return field != null && field.equals(dictationField) && enterText(field, text);
    }

    @Override protected void onServiceConnected() { active = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}
    @Override public void onDestroy() {
        if (active == this) active = null;
        super.onDestroy();
    }

    String execute(String speech) {
        if (getSystemService(KeyguardManager.class).isKeyguardLocked()) return "Unlock your phone first.";
        String query = Commands.payload(speech, "google search for|google search|search google for|search google|google");
        if (query != null) return search(query);
        String command = Commands.normalize(speech);
        int option = Commands.choiceNumber(command);
        if (option > 0) return chooseSearch(option);
        if (command.equals("search it") || command.equals("search this") || command.equals("show search options")
                || command.equals("search here")) return findSearchOptions();
        String inAppQuery = Commands.payload(speech, "search here for|search this app for|search for");
        if (inAppQuery != null) return searchCurrentField(inAppQuery);
        String text = Commands.payload(speech, "do reply this to him|do reply this to her|reply with|reply|type|write");
        if (text != null) return dictate(text);
        return switch (command) {
            case "go home", "home" -> global(GLOBAL_ACTION_HOME);
            case "go back", "back" -> global(GLOBAL_ACTION_BACK);
            case "recent apps" -> global(GLOBAL_ACTION_RECENTS);
            case "show notifications" -> global(GLOBAL_ACTION_NOTIFICATIONS);
            case "quick settings" -> global(GLOBAL_ACTION_QUICK_SETTINGS);
            case "lock phone" -> global(GLOBAL_ACTION_LOCK_SCREEN);
            case "scroll down" -> scroll(true);
            case "scroll up" -> scroll(false);
            case "read screen", "read the screen" -> inspect(null);
            default -> {
                if (command.startsWith("open ")) yield open(command.substring(5).strip());
                if (command.equals("send reply") || command.equals("send message")) yield inspect("send");
                if (command.startsWith("tap ")) yield inspect(command.substring(4).strip());
                yield "Try open Calculator, go back, or read screen.";
            }
        };
    }

    private String global(int action) {
        return performGlobalAction(action) ? null : "That action is unavailable here.";
    }

    private String open(String name) {
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        String packageName = null;
        for (ResolveInfo app : getPackageManager().queryIntentActivities(launcher, 0)) {
            if (!Commands.normalize(app.loadLabel(getPackageManager()).toString()).equals(name)) continue;
            String candidate = app.activityInfo.packageName;
            if (packageName != null && !packageName.equals(candidate)) return "More than one app has that name.";
            packageName = candidate;
        }

        if (packageName == null) return "I couldn't find an app named " + name + ".";
        Intent launch = getPackageManager().getLaunchIntentForPackage(packageName);
        if (launch == null) return "I couldn't open " + name + ".";
        startActivity(launch);
        return null;
    }

    private String findSearchOptions() {
        searchChoices = List.of();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return "I can't read search controls on this screen.";
        ArrayDeque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        ArrayList<SearchChoice> found = new ArrayList<>();
        pending.add(root);
        int remaining = 750;
        while (!pending.isEmpty() && remaining-- > 0 && found.size() < 5) {
            AccessibilityNodeInfo node = pending.removeFirst();
            if (node.isVisibleToUser() && node.isEnabled() && !node.isPassword()) {
                String label = searchLabel(node);
                if (label != null) {
                    AccessibilityNodeInfo target = node.isEditable() ? node : clickableAncestor(node);
                    if (target != null && found.stream().noneMatch(choice -> choice.node().equals(target))) {
                        found.add(new SearchChoice(label, target));
                    }
                }
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) pending.addLast(child);
            }
        }
        if (found.isEmpty()) return "I couldn't find a labeled search control. Open the search section and select its text field.";
        searchChoices = List.copyOf(found);
        choicesUntil = SystemClock.elapsedRealtime() + 60000;
        StringBuilder response = new StringBuilder("I found these search controls. ");
        for (int i = 0; i < found.size(); i++) {
            response.append("Option ").append(i + 1).append(", ").append(found.get(i).label()).append(". ");
        }
        return response.append("Say Hey AMMY, option, and the number you want.").toString();
    }

    private String searchLabel(AccessibilityNodeInfo node) {
        CharSequence[] labels = {node.getHintText(), node.getContentDescription(), node.getText()};
        for (CharSequence label : labels) {
            if (label == null) continue;
            String value = label.toString().strip();
            if (Commands.normalize(value).matches(".*\\b(?:search|find|look up|train number|train name)\\b.*")) {
                return value.substring(0, Math.min(value.length(), 90));
            }
        }
        return null;
    }

    private String chooseSearch(int number) {
        if (SystemClock.elapsedRealtime() >= choicesUntil || searchChoices.isEmpty()) {
            return "Say show search options first.";
        }
        if (number > searchChoices.size()) return "Choose an option from one to " + searchChoices.size() + ".";
        SearchChoice choice = searchChoices.get(number - 1);
        searchChoices = List.of();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        AccessibilityNodeInfo node = choice.node();
        if (root == null || root.getWindowId() != node.getWindowId() || !node.refresh()
                || !node.isVisibleToUser() || !node.isEnabled() || node.isPassword()) {
            return "The screen changed. Ask for search options again.";
        }
        boolean opened = node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        if (!opened && node.isEditable()) opened = node.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        return opened ? "Selected " + choice.label() + ". Say Hey AMMY, search here for, followed by your query."
            : "I couldn't select that search control.";
    }

    private String searchCurrentField(String query) {
        if (query.isBlank()) return "Say what you want to find.";
        AccessibilityNodeInfo field = focusedTextField();
        if (field == null) return "Select the search text field first.";
        if (searchLabel(field) == null) return "The selected field isn't labeled as search. You can use the type command to enter the query.";
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query);
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return "The search field refused text entry.";
        AccessibilityNodeInfo updated = focusedTextField();
        if (updated != null && field.equals(updated)
                && updated.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId())) {
            return "Search entered.";
        }
        return "I entered your query. If the app hasn't searched yet, say tap followed by the search button's label.";
    }

    private String search(String query) {
        if (query.isBlank()) return "Say what you'd like to search Google for.";
        Uri url = Uri.parse("https://www.google.com/search").buildUpon()
            .appendQueryParameter("q", query).build();
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return null;
        } catch (android.content.ActivityNotFoundException error) {
            return "There is no browser available to open Google.";
        }
    }

    private String dictate(String text) {
        if (text.isBlank()) return "Say type, followed by the words you want to enter.";
        AccessibilityNodeInfo field = focusedTextField();
        if (field == null) return "Select an editable text field in the app first.";
        return enterText(field, text) ? null : "This text field refused dictation.";
    }

    private AccessibilityNodeInfo focusedTextField() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        AccessibilityNodeInfo field = root == null ? null : root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (field == null || !field.isVisibleToUser() || !field.isEditable() || !field.isEnabled()
                || field.isPassword() || !field.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT)) {
            return null;
        }
        return field;
    }

    private boolean enterText(AccessibilityNodeInfo field, String text) {
        CharSequence current = field.getText();
        String existing = current == null || field.isShowingHintText() ? "" : current.toString();
        int first = field.getTextSelectionStart();
        int last = field.getTextSelectionEnd();
        boolean hasSelection = first >= 0 && first <= existing.length() && last >= 0 && last <= existing.length();
        int start = hasSelection ? Math.min(first, last) : existing.length();
        int end = hasSelection ? Math.max(first, last) : existing.length();
        String before = existing.substring(0, start);
        String after = existing.substring(end);
        String spacing = start == end && start == existing.length() && !before.isEmpty()
            && !Character.isWhitespace(before.charAt(before.length() - 1)) ? " " : "";
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, before + spacing + text + after);
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    private String scroll(boolean down) {
        var metrics = getResources().getDisplayMetrics();
        float middle = metrics.widthPixels / 2f;
        float top = metrics.heightPixels * .33f;
        float bottom = metrics.heightPixels * .72f;
        Path path = new Path();
        path.moveTo(middle, down ? bottom : top);
        path.lineTo(middle, down ? top : bottom);
        GestureDescription gesture = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path, 0, 360)).build();
        return dispatchGesture(gesture, null, null) ? null : "I couldn't scroll here.";
    }

    private String inspect(String target) {
        if ("".equals(target)) return "Say the label you want me to tap.";
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return "I can't access this screen.";
        ArrayDeque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(root);
        LinkedHashSet<String> labels = new LinkedHashSet<>();
        AccessibilityNodeInfo match = null;
        int remaining = 750;
        while (!pending.isEmpty() && remaining-- > 0) {
            AccessibilityNodeInfo node = pending.removeFirst();
            if (node.isPassword()) continue;
            if (node.isVisibleToUser()) {
                CharSequence label = node.getText();
                CharSequence description = node.getContentDescription();
                if (target == null) {
                    CharSequence display = label != null ? label : description;
                    if (display != null && !display.toString().isBlank()) {
                        String value = display.toString().strip();
                        labels.add(value.substring(0, Math.min(160, value.length())));
                        if (labels.size() == 12) break;
                    }
                } else if (matches(label, target) || matches(description, target)) {
                    AccessibilityNodeInfo button = clickableAncestor(node);
                    if (button != null && match != null && !match.equals(button)) {
                        return "There are multiple controls named " + target + ".";
                    }
                    if (button != null) match = button;
                }
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) pending.addLast(child);
            }
        }
        if (target == null) return labels.isEmpty() ? "I couldn't find readable labels." : String.join(". ", labels);
        if (match == null || !pending.isEmpty()) return "I couldn't identify one tappable control named " + target + ".";
        return match.performAction(AccessibilityNodeInfo.ACTION_CLICK) ? null : "I couldn't tap " + target + ".";
    }

    private boolean matches(CharSequence label, String target) {
        return label != null && Commands.normalize(label.toString()).equals(target);
    }

    private AccessibilityNodeInfo clickableAncestor(AccessibilityNodeInfo node) {
        for (int level = 0; node != null && level < 8; level++, node = node.getParent()) {
            if (node.isClickable() && node.isEnabled() && node.isVisibleToUser()) return node;
        }
        return null;
    }
}
