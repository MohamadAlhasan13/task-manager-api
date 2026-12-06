package com.taskmanager.api.security;

import java.util.UUID;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/** The signed-in user of the current request, taken from the validated JWT. */
@Component
public class CurrentUser {

	/** @throws AuthenticationCredentialsNotFoundException (401) when the request has no valid token */
	public UUID id() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication instanceof JwtAuthenticationToken jwt) {
			try {
				return UUID.fromString(jwt.getName());
			}
			catch (IllegalArgumentException ex) {
				// Signed by us but without a UUID subject: treat it like a bad token.
			}
		}
		throw new AuthenticationCredentialsNotFoundException("No authenticated user");
	}

}
