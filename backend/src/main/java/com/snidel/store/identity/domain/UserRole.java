package com.snidel.store.identity.domain;

public enum UserRole {
    CUSTOMER,
    STAFF,
    CSKH,
    MERCHANDISER,
    ADMIN;

    public boolean isBackoffice() {
        return this == STAFF || this == CSKH || this == MERCHANDISER || this == ADMIN;
    }
}
