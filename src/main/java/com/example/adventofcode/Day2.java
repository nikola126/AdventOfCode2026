package com.example.adventofcode;

import lombok.SneakyThrows;

import java.io.File;
import java.util.*;

public class Day2 {
    public final String FILE_DIR = "./src/main/resources/day2.txt";
    public File file = new File(FILE_DIR);
    public Scanner scanner;

    @SneakyThrows
    public Day2() {
        partOne();
    }

    @SneakyThrows
    private void partOne() {
        scanner = new Scanner(file);
        String path = "roygbv";
        int currentPos = 0;
        long distance = 0;

        String line = scanner.nextLine();

        for (Character nextChar : line.toCharArray()) {
            char currentChar = path.charAt(currentPos);

            if (nextChar == currentChar) {
                distance += 6;
                continue;
            }

            if (currentChar == 'r') {
                if (nextChar == 'o') {
                    currentPos = 1;
                    distance += 1;
                } else if (nextChar == 'y') {
                    currentPos = 2;
                    distance += 2;
                } else if (nextChar == 'g') {
                    currentPos = 3;
                    distance += 3;
                } else if (nextChar == 'b') {
                    currentPos = 4;
                    distance += 4;
                } else if (nextChar == 'v') {
                    currentPos = 5;
                    distance += 5;
                }
            }

            if (currentChar == 'o') {
                if (nextChar == 'y') {
                    currentPos = 2;
                    distance += 1;
                } else if (nextChar == 'g') {
                    currentPos = 3;
                    distance += 2;
                } else if (nextChar == 'b') {
                    currentPos = 4;
                    distance += 3;
                } else if (nextChar == 'v') {
                    currentPos = 5;
                    distance += 4;
                } else if (nextChar == 'r') {
                    currentPos = 0;
                    distance += 5;
                }
            }

            if (currentChar == 'y') {
                if (nextChar == 'g') {
                    currentPos = 3;
                    distance += 1;
                } else if (nextChar == 'b') {
                    currentPos = 4;
                    distance += 2;
                } else if (nextChar == 'v') {
                    currentPos = 5;
                    distance += 3;
                } else if (nextChar == 'r') {
                    currentPos = 0;
                    distance += 4;
                } else if (nextChar == 'o') {
                    currentPos = 1;
                    distance += 5;
                }
            }

            if (currentChar == 'g') {
                if (nextChar == 'b') {
                    currentPos = 4;
                    distance += 1;
                } else if (nextChar == 'v') {
                    currentPos = 5;
                    distance += 2;
                } else if (nextChar == 'r') {
                    currentPos = 0;
                    distance += 3;
                } else if (nextChar == 'o') {
                    currentPos = 1;
                    distance += 4;
                } else if (nextChar == 'y') {
                    currentPos = 2;
                    distance += 5;
                }
            }

            if (currentChar == 'b') {
                if (nextChar == 'v') {
                    currentPos = 5;
                    distance += 1;
                } else if (nextChar == 'r') {
                    currentPos = 0;
                    distance += 2;
                } else if (nextChar == 'o') {
                    currentPos = 1;
                    distance += 3;
                } else if (nextChar == 'y') {
                    currentPos = 2;
                    distance += 4;
                } else if (nextChar == 'g') {
                    currentPos = 3;
                    distance += 5;
                }
            }

            if (currentChar == 'v') {
                if (nextChar == 'r') {
                    currentPos = 0;
                    distance += 1;
                } else if (nextChar == 'o') {
                    currentPos = 1;
                    distance += 2;
                } else if (nextChar == 'y') {
                    currentPos = 2;
                    distance += 3;
                } else if (nextChar == 'g') {
                    currentPos = 3;
                    distance += 4;
                } else if (nextChar == 'b') {
                    currentPos = 4;
                    distance += 5;
                }
            }
        }

        System.out.println("Day 2 Part 1: " + distance);
    }

}
