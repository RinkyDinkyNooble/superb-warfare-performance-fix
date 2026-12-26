package com.rinkynooble.superbwarfareperformancefix.rules;

/** What is wrong with a rule, in words for whoever wrote it. */
final class RuleException extends Exception {
    RuleException(String message) {
        super(message, null, false, false);
    }
}
