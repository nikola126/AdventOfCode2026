package com.example.adventofcode;

import lombok.SneakyThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class Day3 {
    public final String FILE_DIR = "./src/main/resources/day3.txt";

    @SneakyThrows
    public Day3() {
        partOne();
        partTwo();
    }

    @SneakyThrows
    private void partOne() {
        List<String> lines = Files.readAllLines(Path.of(FILE_DIR));
        Set<Point> trees = new HashSet<>();
        int count = 0;

        for (int x = 0; x < lines.size(); x++) {
            for (int y = 0; y < lines.get(x).length(); y++) {
                char c = lines.get(x).charAt(y);

                if (c == '#') {
                    trees.add(new Point(x, y));
                }
            }
        }

        for (Point tree : trees) {
            for (int i = 1; i < lines.size(); i++) {
                Point right = new Point(tree.x() + i, tree.y());
                Point down = new Point(tree.x(), tree.y() + i);
                Point diag = new Point(tree.x() + i, tree.y() + i);

                if (trees.containsAll(List.of(right, down, diag))) {
                    count += 1;
                }
            }
        }

        System.out.println("Day 3 Part 1: " + count);
    }

    @SneakyThrows
    private void partTwo() {
        List<String> lines = Files.readAllLines(Path.of(FILE_DIR));
        Set<Point> trees = new HashSet<>();
        int count = 0;

        for (int x = 0; x < lines.size(); x++) {
            for (int y = 0; y < lines.get(x).length(); y++) {
                char c = lines.get(x).charAt(y);

                if (c == '#') {
                    trees.add(new Point(x, y));
                }
            }
        }

        for (Point tree : trees) {
            for (int i = 1; i < lines.size(); i++) {
                for (int j = 0; j < lines.size(); j++) {
                    Point rightDown = new Point(tree.x() + i, tree.y() + j);
                    Point leftDown = new Point(tree.x() + i - j, tree.y() + i + j);
                    Point diagDown = new Point(tree.x() - j, tree.y() + i);

                    if (trees.containsAll(List.of(rightDown, leftDown, diagDown))) {
                        count += 1;
                    }
                }

            }
        }

        System.out.println("Day 3 Part 2: " + count);
    }

}
