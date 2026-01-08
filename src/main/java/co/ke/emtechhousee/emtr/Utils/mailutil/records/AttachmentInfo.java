package co.ke.emtechhousee.emtr.Utils.mailutil.records;

public record AttachmentInfo(
        String filename,
        String filepath,
        long size,
        String emailSubject,
        String emailFrom,
        String emailDate,
        String messageId

) {

}
