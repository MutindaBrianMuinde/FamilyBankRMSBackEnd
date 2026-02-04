package co.ke.emtechhousee.emtr.Utils.Httum;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.*;

import java.util.Date;
import java.util.List;

@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
@ToString
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class EntityResponseHttum<T> {
    private String message;
    private T entity;
    private Integer statusCode;
    private Boolean reconStatus;
    private Date reconDate;

}
