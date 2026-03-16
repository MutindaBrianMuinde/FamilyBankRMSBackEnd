package co.ke.emtechhousee.emtr.Auth.AuthenticationModule.utils;

import lombok.*;

import java.util.Date;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@ToString
public class EntityResponse<T> {
    private String message;
    private T entity;
    private Integer statusCode;
    private Boolean reconStatus;
    private Date reconDate;
}
