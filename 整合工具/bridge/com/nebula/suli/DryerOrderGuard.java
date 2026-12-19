package com.nebula.suli;

/** Pure ordering and account guard for one current dryer-code notification. */
final class DryerOrderGuard {
    static final long MAX_AGE_MS = 15 * 60 * 1000L;

    static boolean present(String text) {
        return text != null && !text.trim().isEmpty();
    }

    static long timestampMillis(long raw) {
        return raw > 0L && raw < 10_000_000_000L ? raw * 1000L : raw;
    }

    static boolean fresh(long created, long now) {
        return created > 0L && created <= now && now - created <= MAX_AGE_MS;
    }

    static boolean matchesAccount(String active, String payloadOwner, String paymentOwner) {
        if (!present(active)) return false;
        return present(payloadOwner) ? active.equals(payloadOwner) : active.equals(paymentOwner);
    }

    /** Equal timestamps for different orders have no reliable ordering. Keep the existing card. */
    static boolean newer(String oldOwner, long oldCreated, String owner, long created) {
        return !owner.equals(oldOwner) || created > oldCreated;
    }

    static String key(String owner, String order) {
        return owner.length() + ":" + owner + order;
    }

    private DryerOrderGuard() {}
}
