package co.ke.emtechhousee.emtr.Auth.Utilities;

import java.io.Serializable;
import java.util.Random;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class PasswordGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();

    private static final String UPPER =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private static final String LOWER =
            "abcdefghijklmnopqrstuvwxyz";

    private static final String DIGITS =
            "0123456789";

    private static final String SPECIAL =
            "@#$%&*!?";

    private static final String ALL =
            UPPER + LOWER + DIGITS + SPECIAL;

    public String generatePassword() {

        int length = 12;

        List<Character> password = new ArrayList<>();

        // Ensure complexity
        password.add(randomChar(UPPER));
        password.add(randomChar(LOWER));
        password.add(randomChar(DIGITS));
        password.add(randomChar(SPECIAL));

        // Fill remaining characters
        for (int i = password.size(); i < length; i++) {
            password.add(randomChar(ALL));
        }

        // Shuffle characters
        Collections.shuffle(password, RANDOM);

        StringBuilder sb = new StringBuilder();

        for (Character ch : password) {
            sb.append(ch);
        }

        return sb.toString();
    }

    private char randomChar(String source) {
        return source.charAt(RANDOM.nextInt(source.length()));
    }



    public int generatePassResetToken()
    {
        Random rn = new Random();
        int token = rn.nextInt(1000000 - 110 + 1) + 2;
        return token;
    }
}
