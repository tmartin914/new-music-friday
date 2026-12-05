package dev.tylermartin.nmf.geo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * US zip code centroids from the Census Bureau's 2024 ZCTA gazetteer (public domain), bundled as
 * {@code geo/zip-codes.csv}: {@code zip,latitude,longitude}.
 */
@Component
public class ZipCodes {

	public record GeoPoint(double latitude, double longitude) {
	}

	private final Map<String, GeoPoint> points;

	public ZipCodes() {
		Map<String, GeoPoint> loaded = new HashMap<>(40_000);
		try (var reader = new BufferedReader(new InputStreamReader(
				new ClassPathResource("geo/zip-codes.csv").getInputStream(), StandardCharsets.US_ASCII))) {
			String line;
			while ((line = reader.readLine()) != null) {
				String[] fields = line.split(",");
				loaded.put(fields[0], new GeoPoint(Double.parseDouble(fields[1]), Double.parseDouble(fields[2])));
			}
		}
		catch (IOException e) {
			throw new UncheckedIOException("Could not load zip codes", e);
		}
		this.points = Map.copyOf(loaded);
	}

	public Optional<GeoPoint> lookup(String zip) {
		return zip == null ? Optional.empty() : Optional.ofNullable(points.get(zip));
	}

}
