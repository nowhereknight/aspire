package com.ajinusa.aspire.service;

/**
 * Only one ADP import runs at a time: an upload and the drop-folder job
 * (and, later, the punch import) take this lock first.
 */
final class ImportLock {

    static final Object LOCK = new Object();

    private ImportLock() {
    }
}
