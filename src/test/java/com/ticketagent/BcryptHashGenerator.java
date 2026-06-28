package com.ticketagent;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

public class BcryptHashGenerator {
    public static void main(String[] args) {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        System.out.println("user123: " + encoder.encode("user123"));
        System.out.println("agent123: " + encoder.encode("agent123"));
        System.out.println("admin123: " + encoder.encode("admin123"));
    }
}
