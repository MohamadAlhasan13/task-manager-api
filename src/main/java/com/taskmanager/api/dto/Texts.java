package com.taskmanager.api.dto;

/** Small text helpers for request records. */
public final class Texts {

	private Texts() {
	}

	/** Optional free text: trimmed, and {@code null} when nothing is left. */
	public static String blankToNull(String value) {
		if (value == null) {
			return null;
		}
		String stripped = value.strip();
		return stripped.isEmpty() ? null : stripped;
	}

}
