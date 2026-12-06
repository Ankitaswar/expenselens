package com.expenselens.common;

/** Thrown when a row does not exist or belongs to another user. Mapped to HTTP 404. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String what, long id) {
        super(what + " " + id + " not found");
    }
}
