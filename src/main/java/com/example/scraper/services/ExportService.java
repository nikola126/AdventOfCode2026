package com.example.scraper.services;

import com.example.scraper.entities.BookEntity;
import com.example.scraper.entities.CategoryEntity;
import com.example.scraper.entities.FeatureEntity;
import com.example.scraper.entities.ImageEntity;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import net.lingala.zip4j.io.outputstream.ZipOutputStream;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.AesKeyStrength;
import net.lingala.zip4j.model.enums.CompressionMethod;
import net.lingala.zip4j.model.enums.EncryptionMethod;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.io.FileSystem;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DurationFormatUtils;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StopWatch;

import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExportService {

    private static final Path EXPORT_DIR = Path.of("exports");
    private static final int BATCH_SIZE = 500;
    private static final CSVFormat CSV_FORMAT = CSVFormat.EXCEL.builder().setDelimiter(';').get();
    private static final String[] BOOK_HEADER = {"site_id", "title", "subtitle", "isbn", "stand", "categories", "description", "images", "url", "scraped_at"};
    private static final String[] FEATURE_HEADER = {"site_id", "name", "text", "url"};
    private static final String LIST_SEPARATOR = " | ";
    private static final DateTimeFormatter FILE_TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final DateTimeFormatter CSV_TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final PersistenceService persistenceService;

    @Async
    public void exportStand(long standId, String standName, String password) {
        List<Long> bookIds = persistenceService.findBookIdsOfStand(standId);
        export(standName, bookIds, password);
    }

    @Async
    public void exportCategory(long categoryId, String categoryName, String password) {
        List<Long> bookIds = persistenceService.findBookIdsOfCategory(categoryId);
        export(categoryName, bookIds, password);
    }

    @SneakyThrows
    private void export(String name, List<Long> bookIds, String password) {
        StopWatch stopWatch = new StopWatch();
        stopWatch.start();

        boolean encrypt = StringUtils.isNotBlank(password);
        char[] zipPassword = null;
        if (encrypt) {
            zipPassword = password.toCharArray();
        }

        String timestamp = LocalDateTime.now().format(FILE_TIMESTAMP);
        String fileName = FileSystem.WINDOWS.toLegalFileName(name + "_" + timestamp + ".zip", '_');
        Files.createDirectories(EXPORT_DIR);
        Path zipFile = EXPORT_DIR.resolve(fileName);
        Path partFile = EXPORT_DIR.resolve(fileName + ".part");
        String encryption = encrypt ? "AES-256" : "none";
        log.info("Exporting {} books of {} to {}, encryption: {}", bookIds.size(), name, zipFile, encryption);

        Path booksCsv = Files.createTempFile("books", ".csv");
        Path featuresCsv = Files.createTempFile("features", ".csv");
        int featureCount = 0;
        int imageCount = 0;
        int missingImageCount = 0;

        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(partFile)), zipPassword)) {
            try (CSVPrinter bookPrinter = newCsvPrinter(booksCsv, BOOK_HEADER);
                 CSVPrinter featurePrinter = newCsvPrinter(featuresCsv, FEATURE_HEADER)) {

                for (int from = 0; from < bookIds.size(); from += BATCH_SIZE) {
                    int to = Math.min(from + BATCH_SIZE, bookIds.size());
                    ExportBatch batch = persistenceService.findExportBatch(bookIds.subList(from, to));

                    for (BookEntity book : batch.getBooks()) {
                        List<String> imagePaths = new ArrayList<>();
                        for (ImageEntity image : batch.imagesOf(book)) {
                            byte[] data = null;
                            if (image.getDownloadedAt() != null) {
                                data = persistenceService.findImageData(image.getId());
                            }
                            if (data == null) {
                                missingImageCount++;
                                continue;
                            }
                            String imagePath = imagePath(book, image);
                            addImage(zip, imagePath, data, encrypt);
                            imagePaths.add(imagePath);
                        }
                        imageCount += imagePaths.size();

                        printBook(bookPrinter, book, imagePaths);
                        for (FeatureEntity feature : batch.featuresOf(book)) {
                            featurePrinter.printRecord(book.getSiteId(), feature.getName(), feature.getText(), feature.getUrl());
                            featureCount++;
                        }
                    }
                    log.info("Exported {}/{} books of {}", to, bookIds.size(), name);
                }
            }
            addFile(zip, "books.csv", booksCsv, encrypt);
            addFile(zip, "features.csv", featuresCsv, encrypt);
        } finally {
            Files.deleteIfExists(booksCsv);
            Files.deleteIfExists(featuresCsv);
        }

        Files.move(partFile, zipFile);
        stopWatch.stop();

        String size = FileUtils.byteCountToDisplaySize(Files.size(zipFile));
        String time = DurationFormatUtils.formatDurationWords(stopWatch.getTotalTimeMillis(), true, true);
        log.info("Exported {} books, {} features and {} images of {} to {} ({}) in {}, {} images not downloaded", bookIds.size(), featureCount, imageCount, name, zipFile, size, time, missingImageCount);
    }

    private CSVPrinter newCsvPrinter(Path file, String[] header) throws IOException {
        BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8);
        writer.write('﻿'); // BOM, so Excel reads the file as UTF-8
        return new CSVPrinter(writer, CSV_FORMAT.builder().setHeader(header).get());
    }

    private void printBook(CSVPrinter printer, BookEntity book, List<String> imagePaths) throws IOException {
        String categories = categoryNames(book);
        String images = String.join(LIST_SEPARATOR, imagePaths);
        String scrapedAt = book.getScrapedAt().atZoneSameInstant(ZoneId.systemDefault()).format(CSV_TIMESTAMP);
        printer.printRecord(book.getSiteId(), book.getTitle(), book.getSubtitle(), book.getIsbn(), book.getStand().getName(), categories, book.getDescription(), images, book.getUrl(), scrapedAt);
    }

    private String categoryNames(BookEntity book) {
        List<String> names = new ArrayList<>();
        for (CategoryEntity category : book.getCategories()) {
            if (category.getParent() == null) {
                names.add(category.getName());
            } else {
                names.add(category.getParent().getName() + " / " + category.getName());
            }
        }
        Collections.sort(names);
        return String.join(LIST_SEPARATOR, names);
    }

    private String imagePath(BookEntity book, ImageEntity image) {
        String fileName = FilenameUtils.getName(StringUtils.substringBefore(image.getUrl(), "?"));
        return "images/" + book.getSiteId() + "/" + fileName;
    }

    private void addImage(ZipOutputStream zip, String path, byte[] data, boolean encrypt) throws IOException {
        ZipParameters parameters = zipParameters(path, encrypt);
        parameters.setCompressionMethod(CompressionMethod.STORE); // already compressed
        parameters.setEntrySize(data.length);
        zip.putNextEntry(parameters);
        zip.write(data);
        zip.closeEntry();
    }

    private void addFile(ZipOutputStream zip, String path, Path file, boolean encrypt) throws IOException {
        zip.putNextEntry(zipParameters(path, encrypt));
        Files.copy(file, zip);
        zip.closeEntry();
    }

    private ZipParameters zipParameters(String path, boolean encrypt) {
        ZipParameters parameters = new ZipParameters();
        parameters.setFileNameInZip(path);
        if (encrypt) {
            parameters.setEncryptFiles(true);
            parameters.setEncryptionMethod(EncryptionMethod.AES);
            parameters.setAesKeyStrength(AesKeyStrength.KEY_STRENGTH_256);
        }
        return parameters;
    }
}
