package dev.tylermartin.nmf.access;

import dev.tylermartin.nmf.AppProperties;
import dev.tylermartin.nmf.email.NoticeEmails;
import dev.tylermartin.nmf.spotify.SpotifyProperties;
import dev.tylermartin.nmf.users.User;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

/** Emails about access requests, sent only after the change commits. A failed email doesn't undo the change. */
@Component
class AccessNotifications {

	private static final Logger log = LoggerFactory.getLogger(AccessNotifications.class);

	private final AccessRequestRepository requests;
	private final AccessService access;
	private final NoticeEmails notices;
	private final AppProperties app;
	private final SpotifyProperties spotify;

	AccessNotifications(AccessRequestRepository requests, AccessService access, NoticeEmails notices, AppProperties app,
			SpotifyProperties spotify) {
		this.requests = requests;
		this.access = access;
		this.notices = notices;
		this.app = app;
		this.spotify = spotify;
	}

	@TransactionalEventListener
	@Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
	void onRequested(AccessEvents.Requested event) {
		User user = requests.findById(event.requestId()).orElseThrow().getUser();
		try {
			notices.sendToAdmin("Spotify access request: " + displayName(user), List.of(
					displayName(user) + " (" + user.getEmail() + ") requested a Spotify playlist.",
					access.slotsUsed() + " of " + spotify.maxUsers() + " Spotify slots are in use.",
					"To approve: add " + user.getEmail()
							+ " under User Management in the Spotify developer dashboard, then approve the request in New Music Friday."),
					"Review Requests", app.webUrl());
		}
		catch (RuntimeException e) {
			log.error("Could not email admin about access request {}", event.requestId(), e);
		}
	}

	@TransactionalEventListener
	@Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
	void onApproved(AccessEvents.Approved event) {
		User user = requests.findById(event.requestId()).orElseThrow().getUser();
		try {
			notices.send(user.getEmail(), "You're approved for a New Music Friday playlist", List.of(
					"Good news: you can now connect your Spotify account.",
					"Once connected, a private \"New Music Friday\" playlist in your Spotify is rebuilt every Friday "
							+ "with the last 30 days of releases from the artists you follow."),
					"Connect Spotify", app.webUrl());
		}
		catch (RuntimeException e) {
			log.error("Could not email user about approval of request {}", event.requestId(), e);
		}
	}

	private static String displayName(User user) {
		return user.getName() == null ? user.getEmail() : user.getName();
	}

}
