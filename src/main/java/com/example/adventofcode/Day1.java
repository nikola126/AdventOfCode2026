package com.example.adventofcode;

import lombok.SneakyThrows;

import java.io.File;
import java.util.*;

public class Day1 {
    public final String FILE_DIR = "./src/main/resources/day1.txt";
    public File file = new File(FILE_DIR);
    public Scanner scanner;

    @SneakyThrows
    public Day1() {
        scanner = new Scanner(file);
        Map<Integer, Integer> counters = new HashMap<>();

        PriorityQueue<Integer> heapMax = new PriorityQueue<>(Comparator.comparingInt(counters::get));
        PriorityQueue<Integer> heapMin = new PriorityQueue<>(Comparator.comparingInt(counters::get).reversed());

        while (scanner.hasNextLine()) {
            Integer number = Integer.parseInt(scanner.nextLine());
            counters.merge(number, 1, Integer::sum);
        }

        for (Map.Entry<Integer, Integer> entry : counters.entrySet()) {
            heapMax.offer(entry.getKey());
            if (heapMax.size() > 3) {
                heapMax.poll();
            }

            heapMin.offer(entry.getKey());
            if (heapMin.size() > 3) {
                heapMin.poll();
            }
        }

        int productMaxThree = 1;
        int productMinThree = 1;

        while (!heapMax.isEmpty()) {
            productMaxThree = productMaxThree * heapMax.poll();
        }

        while (!heapMin.isEmpty()) {
            productMinThree = productMinThree * heapMin.poll();
        }

        System.out.println("Day 1 Part 1: " + productMaxThree);
        System.out.println("Day 1 Part 2: " + productMinThree);
    }

}
