package uk.gov.moj.cpp.prosecution.casefile.command.api.service;

public class CourtSchedulerUnavailableException extends RuntimeException {

    public CourtSchedulerUnavailableException(final String message) {
        super(message);
    }

    public CourtSchedulerUnavailableException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
