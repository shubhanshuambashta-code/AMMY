package app.ammy.assistant;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Commands {
    private static final Pattern WAKE = Pattern.compile(
        "^hey\\s+(?:ammy|amie|amy|ammie)(?=$|[\\s,!.?])", Pattern.CASE_INSENSITIVE);

    static String afterWake(String speech) {
        Matcher match = WAKE.matcher(speech.strip());
        return match.find() ? speech.strip().substring(match.end()).replaceFirst("^[\\s,!.?]+", "") : null;
    }

    static String payload(String speech, String verbs) {
        Matcher match = Pattern.compile("^(?:" + verbs + ")\\b[\\s,:]*", Pattern.CASE_INSENSITIVE)
            .matcher(speech.strip());
        return match.find() ? speech.strip().substring(match.end()).strip() : null;
    }

    static int choiceNumber(String speech) {
        String choice = normalize(speech).replaceFirst("^(?:(?:choose|select)\\s+)?(?:option\\s+)?", "");
        return switch (choice) {
            case "1", "one", "first" -> 1;
            case "2", "two", "second" -> 2;
            case "3", "three", "third" -> 3;
            case "4", "four", "fourth" -> 4;
            case "5", "five", "fifth" -> 5;
            default -> 0;
        };
    }

    static String normalize(String text) {
        return text.strip().toLowerCase(Locale.ROOT).replaceAll("[.!?]+$", "").replaceAll("\\s+", " ");
    }
}
