package co.ke.emtechhousee.emtr.Settlements.shared.dto;

/**
 * Wraps a posting-file payload so that the controller can select
 * the correct Content-Type and filename for each module type.
 */
public record PostingFileResult(byte[] bytes, String filename, String contentType) {
}
