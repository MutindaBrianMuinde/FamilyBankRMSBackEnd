package co.ke.emtechhousee.emtr.Management.DTO;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AssigneeDTO {
    private String name;
    private String email;
}
