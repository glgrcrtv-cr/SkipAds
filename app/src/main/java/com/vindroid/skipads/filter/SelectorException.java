package com.vindroid.skipads.filter;

/** Selector no válido o no soportado; el mensaje es el motivo en español. */
public final class SelectorException extends Exception {
    public SelectorException(String reason) {
        super(reason);
    }
}
