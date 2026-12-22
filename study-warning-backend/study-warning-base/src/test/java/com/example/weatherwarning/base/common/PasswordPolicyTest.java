package com.example.weatherwarning.base.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PasswordPolicyTest {

    @Test
    void acceptsLettersAndDigitsWithinLength() {
        assertDoesNotThrow(() -> PasswordPolicy.validate("Admin@123"));
    }

    @Test
    void rejectsTooShortOrSingleCharacterClass() {
        assertThrows(ApiException.class, () -> PasswordPolicy.validate("Ab1"));
        assertThrows(ApiException.class, () -> PasswordPolicy.validate("abcdefgh"));
        assertThrows(ApiException.class, () -> PasswordPolicy.validate("12345678"));
    }

    @Test
    void rejectsPasswordBeyondBcryptByteLimit() {
        StringBuilder password = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            password.append("密码");
        }
        password.append('1');
        assertThrows(ApiException.class, () -> PasswordPolicy.validate(password.toString()));
    }
}
