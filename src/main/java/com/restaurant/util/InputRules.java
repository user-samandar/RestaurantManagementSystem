package com.restaurant.util;

import java.util.regex.Pattern;

/**
 * Validation rules shared by the registration window and the manager's
 * employee forms, so every account is created under the same policy.
 *
 * <p>Each method returns {@code null} when the value is valid, otherwise a
 * message that can be shown to the user as-is.</p>
 */
public final class InputRules {

    public static final int MIN_PASSWORD_LENGTH = 8;

    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9._-]{3,30}$");
    private static final Pattern EMAIL    = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$");
    private static final Pattern LETTER   = Pattern.compile("[A-Za-z]");
    private static final Pattern DIGIT    = Pattern.compile("[0-9]");
    private static final Pattern LAST4    = Pattern.compile("^[0-9]{4}$");

    private InputRules() {}

    public static String checkUsername(String username) {
        if (username == null || username.isBlank()) return "Username is required.";
        if (!USERNAME.matcher(username).matches())
            return "Username must be 3–30 characters: letters, digits, dot, dash or underscore.";
        return null;
    }

    public static String checkEmail(String email) {
        if (email == null || email.isBlank()) return "Email is required.";
        if (!EMAIL.matcher(email).matches()) return "Enter a valid email address, e.g. name@example.com.";
        return null;
    }

    public static String checkPassword(String password) {
        if (password == null || password.isEmpty()) return "Password is required.";
        if (password.length() < MIN_PASSWORD_LENGTH)
            return "Password must be at least " + MIN_PASSWORD_LENGTH + " characters.";
        if (!LETTER.matcher(password).find() || !DIGIT.matcher(password).find())
            return "Password must contain at least one letter and one digit.";
        return null;
    }

    /** True when {@code value} is exactly four digits (card last-four). */
    public static boolean isLastFour(String value) {
        return value != null && LAST4.matcher(value).matches();
    }
}
