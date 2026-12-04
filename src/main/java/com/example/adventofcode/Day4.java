package com.example.adventofcode;

import lombok.SneakyThrows;

import java.io.File;
import java.util.*;

public class Day4 {
    public final String FILE_DIR = "./src/main/resources/day4.txt";

    @SneakyThrows
    public Day4() {
        partOne();
        partTwo();
    }

    @SneakyThrows
    private void partOne() {
        Scanner scanner = new Scanner(new File(FILE_DIR));
        long count = 0;

        while (scanner.hasNextLine()) {
            String barcode = scanner.nextLine();
            count = getCount(count, barcode);
        }

        System.out.println("Day 4 Part 1: " + count);
    }

    @SneakyThrows
    private void partTwo() {
        Scanner scanner = new Scanner(new File(FILE_DIR));
        long count = 0;

        StringBuilder sb = new StringBuilder();

        while (scanner.hasNextLine()) {
            sb.append(scanner.nextLine());
        }

        String barcode = sb.toString();
        count = getCount(count, barcode);

        System.out.println("Day 4 Part 2: " + count);
    }

    private long getCount(long prevCount, String barcode) {
        long count = 0;
        long min = barcode.length();

        for (int step = 1; step < barcode.length(); step++) {
            boolean allSameColor = true;

            for (int i = 0; i < step; i++) {
                StringBuilder full = new StringBuilder();
                StringBuilder segment = new StringBuilder();
                for (int idx = i; idx < barcode.length(); idx += step) {
                    full.append(barcode.charAt(idx));
                    if (barcode.charAt(idx) != '?') {
                        segment.append(barcode.charAt(idx));
                    }
                }

                int countUniques = countUniqueLetters(segment.toString());
//                System.out.printf("Full: [%s] Jump over %d Segment: [%s] Unique Colors: [%d]\n", full, jump, segment, countUniques);
                if (countUniques > 1) {
//                    System.out.println("Different colors");
                    allSameColor = false;
                    break;
                }
            }

            if (allSameColor) {
//                System.out.printf("Same colors, new min: [%d]\n", jump);
                min = step;
                break;
            }
        }

//        System.out.printf("Barcode: [%s] Add [%d] to count\n", barcode, min);
        count += min;
        return prevCount + count;
    }

    private int countUniqueLetters(String segment) {
        Set<Character> set = new HashSet<>();
        for (Character c : segment.toCharArray()) {
            set.add(c);
        }

        return set.size();
    }

}
