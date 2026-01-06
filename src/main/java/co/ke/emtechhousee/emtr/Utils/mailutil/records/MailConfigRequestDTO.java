package co.ke.emtechhousee.emtr.Utils.mailutil.records;

import co.ke.emtechhousee.emtr.Utils.mailutil.MailConfigEntity;

import java.util.List;

public record MailConfigRequestDTO(
        long id,

        String email,

        String securityJsonLocation,

        int downloadInterval,

        List<String> fileNames,

        String downloadDir,

        List<String> scopes,

        String tokensDir


) {
    public static MailConfigRequestDTO fromEntityToResponseDto(MailConfigEntity mailConfigEntity) {
        return new MailConfigRequestDTO(
                mailConfigEntity.getId(),
                mailConfigEntity.getEmail(),
                mailConfigEntity.getSecurityJsonLocation(),
                mailConfigEntity.getDownloadInterval(),
                mailConfigEntity.getFileNames(),
                mailConfigEntity.getDownloadDir(),
                mailConfigEntity.getScopes(),
                mailConfigEntity.getTokensDir()
        );


    }

    public static MailConfigEntity fromResponseDtoToEntity(MailConfigRequestDTO mailConfigRequestDTO) {
        return MailConfigEntity.builder()
                .email(mailConfigRequestDTO.email)
                .securityJsonLocation(mailConfigRequestDTO.securityJsonLocation)
                .downloadInterval(mailConfigRequestDTO.downloadInterval)
                .fileNames(mailConfigRequestDTO.fileNames)
                .downloadDir(mailConfigRequestDTO.downloadDir)
                .scopes(mailConfigRequestDTO.scopes)
                .tokensDir(mailConfigRequestDTO.tokensDir)
                .build();
    }
}
