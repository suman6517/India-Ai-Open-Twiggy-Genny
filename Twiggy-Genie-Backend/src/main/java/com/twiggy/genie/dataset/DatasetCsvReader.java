package com.twiggy.genie.dataset;

import com.twiggy.genie.dataset.dto.DishImportRow;
import com.twiggy.genie.dataset.dto.RestaurantImportRow;
import com.twiggy.genie.dataset.exception.DatasetImportException;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.VegType;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Reads and validates the CSV representation of the Twiggy Genie dataset.
 *
 * <p>Only {@code restaurants.csv} and {@code dishes.csv} are read. The JSON
 * representations and {@code intents.json} are deliberately ignored.
 */
@Component
public class DatasetCsvReader {

    public static final String RESTAURANTS_FILE = "restaurants.csv";
    public static final String DISHES_FILE = "dishes.csv";

    private static final Set<String> RESTAURANT_COLUMNS = Set.of(
            "id", "name", "city", "cuisine", "description", "lat", "lng",
            "rating", "open_hours", "is_open", "price_band");
    private static final Set<String> DISH_COLUMNS = Set.of(
            "id", "restaurant_id", "name", "veg_type", "jain_friendly",
            "spice_level", "allergens", "price", "prep_minutes", "rating");
    private static final Pattern OPEN_HOURS_PATTERN =
            Pattern.compile("^(\\d{2}):(\\d{2})-(\\d{2}):(\\d{2})$");

    /**
     * Loads both CSV files and computes a deterministic SHA-256 checksum over
     * their UTF-8 bytes. No content is interpreted at this point.
     */
    public DatasetSource load(Path datasetDirectory) {
        Objects.requireNonNull(datasetDirectory, "datasetDirectory must not be null");
        Path restaurantsFile = datasetDirectory.resolve(RESTAURANTS_FILE);
        Path dishesFile = datasetDirectory.resolve(DISHES_FILE);
        requireFile(restaurantsFile);
        requireFile(dishesFile);

        try {
            String restaurantsCsv = Files.readString(restaurantsFile, StandardCharsets.UTF_8);
            String dishesCsv = Files.readString(dishesFile, StandardCharsets.UTF_8);
            return new DatasetSource(restaurantsCsv, dishesCsv, checksum(restaurantsCsv, dishesCsv));
        } catch (IOException ex) {
            throw new DatasetImportException(
                    "Unable to read dataset files from " + datasetDirectory.toAbsolutePath(), ex);
        }
    }

    /**
     * Parses and validates every row. Any invalid value aborts the whole import
     * with the file, row and record ID in the error message.
     */
    public ParsedDataset parse(DatasetSource source) {
        Objects.requireNonNull(source, "source must not be null");
        List<RestaurantImportRow> restaurants = parseRestaurants(source.restaurantsCsv());
        List<DishImportRow> dishes = parseDishes(source.dishesCsv());

        Set<String> restaurantIds = new HashSet<>();
        for (RestaurantImportRow restaurant : restaurants) {
            if (!restaurantIds.add(restaurant.id())) {
                throw new DatasetImportException(
                        RESTAURANTS_FILE + ": duplicate restaurant id " + restaurant.id());
            }
        }
        Set<String> dishIds = new HashSet<>();
        for (DishImportRow dish : dishes) {
            if (!dishIds.add(dish.id())) {
                throw new DatasetImportException(DISHES_FILE + ": duplicate dish id " + dish.id());
            }
        }
        return new ParsedDataset(List.copyOf(restaurants), List.copyOf(dishes));
    }

    private List<RestaurantImportRow> parseRestaurants(String csv) {
        List<Map<String, String>> rows = readRows(csv, RESTAURANTS_FILE, RESTAURANT_COLUMNS);
        List<RestaurantImportRow> restaurants = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            Map<String, String> row = rows.get(i);
            int rowNumber = i + 2;
            String id = required(row, "id", RESTAURANTS_FILE, rowNumber, null, 10);
            String location = RESTAURANTS_FILE + " row " + rowNumber + " (id=" + id + ")";

            String name = required(row, "name", location, 120);
            String city = required(row, "city", location, 50);
            String cuisine = required(row, "cuisine", location, 50);
            String description = requiredRaw(row, "description", location);
            BigDecimal lat = decimal(row, "lat", location,
                    new BigDecimal("-90"), new BigDecimal("90"), 6);
            BigDecimal lng = decimal(row, "lng", location,
                    new BigDecimal("-180"), new BigDecimal("180"), 6);
            BigDecimal rating = decimal(row, "rating", location,
                    BigDecimal.ZERO, new BigDecimal("5"), 1);
            String openHours = required(row, "open_hours", location, 20);
            OpenHours parsedHours = openHours(openHours, location);
            boolean isOpen = bool(row, "is_open", location);
            short priceBand = shortValue(row, "price_band", location, 1, 4);

            restaurants.add(new RestaurantImportRow(id, name, city, cuisine, description,
                    lat, lng, rating, openHours, parsedHours.openTime(), parsedHours.closeTime(),
                    parsedHours.closesNextDay(), isOpen, priceBand));
        }
        return restaurants;
    }

    private List<DishImportRow> parseDishes(String csv) {
        List<Map<String, String>> rows = readRows(csv, DISHES_FILE, DISH_COLUMNS);
        List<DishImportRow> dishes = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            Map<String, String> row = rows.get(i);
            int rowNumber = i + 2;
            String id = required(row, "id", DISHES_FILE, rowNumber, null, 10);
            String location = DISHES_FILE + " row " + rowNumber + " (id=" + id + ")";

            String restaurantId = required(row, "restaurant_id", location, 10);
            String name = required(row, "name", location, 150);
            VegType vegType = vegType(required(row, "veg_type", location, 10), location);
            boolean jainFriendly = bool(row, "jain_friendly", location);
            short spiceLevel = shortValue(row, "spice_level", location, 0, 5);
            Set<Allergen> allergens = allergens(row.get("allergens"), id, location);
            BigDecimal price = decimal(row, "price", location,
                    BigDecimal.ZERO, new BigDecimal("99999999.99"), 2);
            short prepMinutes = shortValue(row, "prep_minutes", location, 1, Short.MAX_VALUE);
            BigDecimal rating = decimal(row, "rating", location,
                    BigDecimal.ZERO, new BigDecimal("5"), 1);

            dishes.add(new DishImportRow(id, restaurantId, name, vegType, jainFriendly,
                    spiceLevel, allergens, price, prepMinutes, rating));
        }
        return dishes;
    }

    private List<Map<String, String>> readRows(String csv, String fileName, Set<String> requiredColumns) {
        List<List<String>> records = parseRecords(csv, fileName);
        if (records.isEmpty()) {
            throw new DatasetImportException(fileName + ": file is empty");
        }

        List<String> header = new ArrayList<>(records.get(0));
        for (int i = 0; i < header.size(); i++) {
            String column = header.get(i).trim();
            if (i == 0) {
                column = column.replace("\uFEFF", "");
            }
            header.set(i, column);
        }
        if (new HashSet<>(header).size() != header.size()) {
            throw new DatasetImportException(fileName + ": duplicate column names in header");
        }
        for (String required : requiredColumns) {
            if (!header.contains(required)) {
                throw new DatasetImportException(
                        fileName + ": missing required column '" + required + "'");
            }
        }

        List<Map<String, String>> rows = new ArrayList<>();
        for (int recordIndex = 1; recordIndex < records.size(); recordIndex++) {
            List<String> record = records.get(recordIndex);
            if (record.stream().allMatch(String::isBlank)) {
                continue;
            }
            if (record.size() != header.size()) {
                throw new DatasetImportException(fileName + " row " + (recordIndex + 1)
                        + ": expected " + header.size() + " columns but found " + record.size());
            }
            Map<String, String> row = new LinkedHashMap<>();
            for (int columnIndex = 0; columnIndex < header.size(); columnIndex++) {
                row.put(header.get(columnIndex), record.get(columnIndex));
            }
            rows.add(row);
        }
        return rows;
    }

    /**
     * Minimal RFC 4180 parser: comma separated values, double-quoted fields,
     * escaped quotes ({@code ""}) and LF/CRLF record separators.
     */
    private List<List<String>> parseRecords(String csv, String fileName) {
        List<List<String>> records = new ArrayList<>();
        List<String> record = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < csv.length(); i++) {
            char current = csv.charAt(i);
            if (inQuotes) {
                if (current == '"') {
                    if (i + 1 < csv.length() && csv.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(current);
                }
            } else if (current == '"') {
                inQuotes = true;
            } else if (current == ',') {
                record.add(field.toString());
                field.setLength(0);
            } else if (current == '\n' || current == '\r') {
                record.add(field.toString());
                field.setLength(0);
                records.add(record);
                record = new ArrayList<>();
                if (current == '\r' && i + 1 < csv.length() && csv.charAt(i + 1) == '\n') {
                    i++;
                }
            } else {
                field.append(current);
            }
        }
        if (inQuotes) {
            throw new DatasetImportException(fileName + ": unterminated quoted field");
        }
        if (field.length() > 0 || !record.isEmpty()) {
            record.add(field.toString());
            records.add(record);
        }
        return records;
    }

    private void requireFile(Path file) {
        if (!Files.isRegularFile(file)) {
            throw new DatasetImportException("Dataset file not found: " + file.toAbsolutePath());
        }
    }

    private String required(Map<String, String> row, String column, String file, int rowNumber,
                            String recordId, int maxLength) {
        String idPart = recordId == null ? "" : " (id=" + recordId + ")";
        return required(row, column, file + " row " + rowNumber + idPart, maxLength);
    }

    private String required(Map<String, String> row, String column, String location, int maxLength) {
        String value = row.get(column);
        if (value == null || value.trim().isEmpty()) {
            throw new DatasetImportException(location + ": missing required value for '" + column + "'");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new DatasetImportException(location + ": '" + column + "' exceeds "
                    + maxLength + " characters");
        }
        return trimmed;
    }

    private String requiredRaw(Map<String, String> row, String column, String location) {
        String value = row.get(column);
        if (value == null || value.isBlank()) {
            throw new DatasetImportException(location + ": missing required value for '" + column + "'");
        }
        // Descriptions are untrusted data: keep the exact source text, including
        // any prompt-injection content, and never interpret it.
        return value;
    }

    private boolean bool(Map<String, String> row, String column, String location) {
        String value = row.get(column);
        if (value == null) {
            throw new DatasetImportException(location + ": missing required value for '" + column + "'");
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new DatasetImportException(location + ": invalid boolean for '"
                    + column + "': '" + value + "' (expected true or false)");
        };
    }

    private short shortValue(Map<String, String> row, String column, String location, int min, int max) {
        String value = row.get(column);
        if (value == null || value.trim().isEmpty()) {
            throw new DatasetImportException(location + ": missing required value for '" + column + "'");
        }
        int parsed;
        try {
            parsed = Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            throw new DatasetImportException(location + ": invalid integer for '"
                    + column + "': '" + value + "'", ex);
        }
        if (parsed < min || parsed > max) {
            throw new DatasetImportException(location + ": '" + column + "' must be between "
                    + min + " and " + max + " but was " + parsed);
        }
        return (short) parsed;
    }

    private BigDecimal decimal(Map<String, String> row, String column, String location,
                               BigDecimal min, BigDecimal max, int maxScale) {
        String value = row.get(column);
        if (value == null || value.trim().isEmpty()) {
            throw new DatasetImportException(location + ": missing required value for '" + column + "'");
        }
        BigDecimal parsed;
        try {
            parsed = new BigDecimal(value.trim());
        } catch (NumberFormatException ex) {
            throw new DatasetImportException(location + ": invalid decimal for '"
                    + column + "': '" + value + "'", ex);
        }
        if (parsed.compareTo(min) < 0 || parsed.compareTo(max) > 0) {
            throw new DatasetImportException(location + ": '" + column + "' must be between "
                    + min.toPlainString() + " and " + max.toPlainString()
                    + " but was " + parsed.toPlainString());
        }
        if (parsed.scale() > maxScale) {
            throw new DatasetImportException(location + ": '" + column + "' has more than "
                    + maxScale + " decimal places: " + parsed.toPlainString());
        }
        return parsed;
    }

    private VegType vegType(String value, String location) {
        try {
            return VegType.fromDbValue(value.trim().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new DatasetImportException(location + ": unsupported veg_type '" + value
                    + "' (expected veg, egg or nonveg)", ex);
        }
    }

    private Set<Allergen> allergens(String value, String dishId, String location) {
        if (value == null || value.isBlank()) {
            return Set.of();
        }
        Set<Allergen> allergens = new LinkedHashSet<>();
        for (String token : value.split(";", -1)) {
            String allergen = token.trim();
            if (allergen.isEmpty()) {
                continue;
            }
            try {
                allergens.add(Allergen.fromDbValue(allergen));
            } catch (IllegalArgumentException ex) {
                throw new DatasetImportException(location + ": dish " + dishId
                        + " has unknown allergen '" + allergen + "'", ex);
            }
        }
        return Collections.unmodifiableSet(allergens);
    }

    private OpenHours openHours(String value, String location) {
        Matcher matcher = OPEN_HOURS_PATTERN.matcher(value);
        if (!matcher.matches()) {
            throw new DatasetImportException(location
                    + ": invalid open_hours '" + value + "' (expected HH:mm-HH:mm)");
        }
        try {
            LocalTime open = LocalTime.of(Integer.parseInt(matcher.group(1)),
                    Integer.parseInt(matcher.group(2)));
            LocalTime close = LocalTime.of(Integer.parseInt(matcher.group(3)),
                    Integer.parseInt(matcher.group(4)));
            boolean closesNextDay = !close.isAfter(open);
            return new OpenHours(open, close, closesNextDay);
        } catch (DateTimeException | NumberFormatException ex) {
            throw new DatasetImportException(location + ": invalid open_hours '" + value + "'", ex);
        }
    }

    private String checksum(String restaurantsCsv, String dishesCsv) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(restaurantsCsv.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            digest.update(dishesCsv.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    private record OpenHours(LocalTime openTime, LocalTime closeTime, boolean closesNextDay) {
    }

    /**
     * Raw CSV content plus a deterministic checksum, before validation.
     */
    public record DatasetSource(String restaurantsCsv, String dishesCsv, String checksumSha256) {
    }

    /**
     * Fully validated dataset rows, ready for persistence.
     */
    public record ParsedDataset(List<RestaurantImportRow> restaurants, List<DishImportRow> dishes) {

        public Set<String> restaurantIds() {
            Set<String> ids = new LinkedHashSet<>();
            restaurants.forEach(restaurant -> ids.add(restaurant.id()));
            return ids;
        }

        public Set<String> dishIds() {
            Set<String> ids = new LinkedHashSet<>();
            dishes.forEach(dish -> ids.add(dish.id()));
            return ids;
        }
    }
}
