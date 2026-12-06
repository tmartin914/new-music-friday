package dev.tylermartin.nmf.email;

import dev.tylermartin.nmf.AppProperties;
import dev.tylermartin.nmf.artists.Artist;
import dev.tylermartin.nmf.concerts.ConcertService;
import dev.tylermartin.nmf.releases.Release;
import dev.tylermartin.nmf.releases.ReleaseArtist;
import dev.tylermartin.nmf.releases.ReleaseArtistRepository;
import dev.tylermartin.nmf.releases.ReleaseType;
import dev.tylermartin.nmf.users.User;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

/** Builds a user's weekly email: one card per followed artist with releases dated in the past week. */
@Service
public class WeeklyDigest {

	private static final DateTimeFormatter RELEASE_DAY = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US);
	private static final DateTimeFormatter PERIOD_DAY = DateTimeFormatter.ofPattern("MMM d", Locale.US);
	private static final DateTimeFormatter SHOW_MONTH = DateTimeFormatter.ofPattern("MMM", Locale.US);
	private static final DateTimeFormatter SHOW_WEEKDAY = DateTimeFormatter.ofPattern("EEE", Locale.US);
	private static final DateTimeFormatter SHOW_TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.US);
	private static final DateTimeFormatter ONSALE = DateTimeFormatter.ofPattern("EEE, MMM d, h:mm a", Locale.US)
		.withZone(ZoneId.of("America/New_York"));
	private static final int SUBJECT_ARTISTS = 3;
	private static final String FONT = "-apple-system,BlinkMacSystemFont,'Segoe UI',Helvetica,Arial,sans-serif";

	private final ReleaseArtistRepository releaseArtists;
	private final ITemplateEngine templates;
	private final AppProperties app;
	private final Clock clock;

	public WeeklyDigest(ReleaseArtistRepository releaseArtists, ITemplateEngine templates, AppProperties app,
			Clock clock) {
		this.releaseArtists = releaseArtists;
		this.templates = templates;
		this.app = app;
		this.clock = clock;
	}

	public record Email(String subject, String html, String text, String unsubscribeUrl, int releaseCount) {
	}

	public record ArtistCard(String name, String initial, String imageUrl, String spotifyUrl, List<ReleaseLine> releases) {
	}

	public record ReleaseLine(String name, String url, String imageUrl, String type, String details, String with,
			LocalDate releaseDate) {
	}

	/** The user's Spotify playlist, for those who connected Spotify. */
	public record PlaylistLink(String url, int trackCount) {
	}

	public record ShowLine(String month, String day, String weekday, String artist, String showName, String details,
			String onsaleNote, String url) {
	}

	/**
	 * Releases dated after {@code runDate - lookbackDays} through {@code runDate}.
	 * @param playlist null if the user has no playlist
	 * @param concerts new shows near the user (empty says there are none this week), or null to leave shows out
	 */
	@Transactional(readOnly = true)
	public Email build(User user, LocalDate runDate, int lookbackDays, PlaylistLink playlist,
			List<ConcertService.Concert> concerts) {
		List<ShowLine> shows = concerts == null ? null : concerts.stream().map(this::show).toList();
		String noShowsNote = shows != null && shows.isEmpty() ? "No new shows within " + user.getRadiusMiles()
				+ " miles of " + user.getZip() + " this week." : null;
		List<ArtistCard> cards = cards(releaseArtists.findForUser(user.getId(), runDate.minusDays(lookbackDays), runDate));
		int releaseCount = cards.stream().mapToInt(card -> card.releases().size()).sum();
		String period = runDate.minusDays(lookbackDays - 1).format(PERIOD_DAY) + " – " + runDate.format(PERIOD_DAY);
		String summary = releaseCount == 0 ? "No new releases from your artists this week"
				: plural(releaseCount, "new release") + " from " + plural(cards.size(), "artist");
		String manageUrl = app.webUrl();
		String unsubscribeUrl = app.apiUrl() + "/unsubscribe?token=" + user.getUnsubscribeToken();

		var context = new Context(Locale.US);
		context.setVariable("font", FONT);
		context.setVariable("period", period);
		context.setVariable("summary", summary);
		context.setVariable("cards", cards);
		context.setVariable("manageUrl", manageUrl);
		context.setVariable("unsubscribeUrl", unsubscribeUrl);
		context.setVariable("playlist", playlist);
		context.setVariable("playlistNote", playlist == null ? null : playlistNote(playlist));
		context.setVariable("shows", shows == null ? List.of() : shows);
		context.setVariable("showsNote", "Within " + user.getRadiusMiles() + " miles of " + user.getZip());
		context.setVariable("noShowsNote", noShowsNote);
		String html = templates.process("email/weekly", context);

		return new Email(subject(cards), html,
				text(period, summary, cards, shows == null ? List.of() : shows, noShowsNote, manageUrl, unsubscribeUrl,
						playlist),
				unsubscribeUrl, releaseCount);
	}

	private ShowLine show(ConcertService.Concert concert) {
		List<String> details = new ArrayList<>(List.of(concert.venue()));
		if (concert.city() != null) {
			details.add(concert.city());
		}
		if (concert.time() != null) {
			details.add(concert.time().format(SHOW_TIME));
		}
		String onsaleNote = concert.onsaleAt() != null && concert.onsaleAt().isAfter(clock.instant())
				? "Tickets on sale " + ONSALE.format(concert.onsaleAt()) + " ET" : null;
		return new ShowLine(concert.date().format(SHOW_MONTH), String.valueOf(concert.date().getDayOfMonth()),
				concert.date().format(SHOW_WEEKDAY), concert.artistName(), concert.showName(),
				String.join(" · ", details), onsaleNote, concert.url());
	}

	private static String playlistNote(PlaylistLink playlist) {
		return "Your New Music Friday playlist has " + plural(playlist.trackCount(), "track")
				+ " from the last 30 days.";
	}

	/**
	 * A collaboration between two followed artists is listed once, under whichever is credited first. Cards with the
	 * newest releases come first.
	 */
	private static List<ArtistCard> cards(List<ReleaseArtist> rows) {
		Map<Long, ReleaseArtist> byRelease = rows.stream()
			.collect(Collectors.toMap(row -> row.getRelease().getId(), Function.identity(),
					(a, b) -> a.getPosition() <= b.getPosition() ? a : b));

		Map<Long, List<ReleaseArtist>> byArtist = byRelease.values()
			.stream()
			.collect(Collectors.groupingBy(row -> row.getArtist().getId(), LinkedHashMap::new, Collectors.toList()));

		List<ArtistCard> cards = new ArrayList<>();
		for (List<ReleaseArtist> artistRows : byArtist.values()) {
			Artist artist = artistRows.getFirst().getArtist();
			List<ReleaseLine> lines = artistRows.stream()
				.map(row -> line(row.getRelease(), artist))
				.sorted(Comparator.comparing(ReleaseLine::releaseDate).reversed().thenComparing(ReleaseLine::name))
				.toList();
			cards.add(new ArtistCard(artist.getName(), artist.getName().substring(0, 1).toUpperCase(Locale.ROOT),
					artist.getImageUrl(), artist.getSpotifyUrl(), lines));
		}
		cards.sort(Comparator.<ArtistCard, LocalDate>comparing(card -> card.releases().getFirst().releaseDate())
			.reversed()
			.thenComparing(ArtistCard::name, String.CASE_INSENSITIVE_ORDER));
		return cards;
	}

	private static ReleaseLine line(Release release, Artist artist) {
		List<String> others = release.getCreditedArtists().stream().filter(name -> !name.equals(artist.getName())).toList();
		boolean oneTrackSingle = release.getType() == ReleaseType.SINGLE && release.getTotalTracks() == 1;
		String details = (oneTrackSingle ? "" : release.getTotalTracks() + " tracks · ")
				+ release.getReleaseDate().format(RELEASE_DAY);
		return new ReleaseLine(release.getName(), release.getSpotifyUrl(), release.getImageUrl(),
				release.getType().label(), details, others.isEmpty() ? null : String.join(", ", others),
				release.getReleaseDate());
	}

	private static String subject(List<ArtistCard> cards) {
		if (cards.isEmpty()) {
			return "New Music Friday: nothing new this week";
		}
		List<String> names = cards.stream().map(ArtistCard::name).toList();
		String subject = "New Music Friday: " + String.join(", ", names.subList(0, Math.min(SUBJECT_ARTISTS, names.size())));
		return names.size() > SUBJECT_ARTISTS ? subject + " +" + (names.size() - SUBJECT_ARTISTS) + " more" : subject;
	}

	private static String text(String period, String summary, List<ArtistCard> cards, List<ShowLine> shows,
			String noShowsNote, String manageUrl, String unsubscribeUrl, PlaylistLink playlist) {
		var text = new StringBuilder("New Music Friday (").append(period).append("): ").append(summary).append('\n');
		if (playlist != null) {
			text.append(playlistNote(playlist)).append('\n').append(playlist.url()).append('\n');
		}
		for (ArtistCard card : cards) {
			text.append('\n').append(card.name()).append('\n');
			for (ReleaseLine line : card.releases()) {
				text.append("  ").append(line.type()).append(": ").append(line.name());
				if (line.with() != null) {
					text.append(" (with ").append(line.with()).append(')');
				}
				text.append(" – ").append(line.details()).append('\n').append("  ").append(line.url()).append('\n');
			}
		}
		if (!shows.isEmpty()) {
			text.append("\nShows near you\n");
			for (ShowLine show : shows) {
				text.append("  ").append(show.weekday()).append(' ').append(show.month()).append(' ').append(show.day())
					.append(": ").append(show.artist());
				if (show.showName() != null) {
					text.append(" (").append(show.showName()).append(')');
				}
				text.append(" – ").append(show.details()).append('\n');
				if (show.onsaleNote() != null) {
					text.append("  ").append(show.onsaleNote()).append('\n');
				}
				text.append("  ").append(show.url()).append('\n');
			}
		}
		if (noShowsNote != null) {
			text.append('\n').append(noShowsNote).append('\n');
		}
		text.append("\nManage your artists: ").append(manageUrl).append('\n');
		text.append("Unsubscribe: ").append(unsubscribeUrl).append('\n');
		return text.toString();
	}

	private static String plural(int count, String noun) {
		return count + " " + noun + (count == 1 ? "" : "s");
	}

}
