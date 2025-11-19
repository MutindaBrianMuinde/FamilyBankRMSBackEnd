package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.subtypes;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferenceRule;
import jakarta.persistence.*;
import lombok.*;


@Entity
@DiscriminatorValue("substring")
@Getter @Setter
public class SubstringRule extends ReferenceRule {
    @Column(name = "col_index", nullable = false)
    private Integer colIndex;

    @Column(nullable = false)
    private Integer start;

    private Integer len;

    private Boolean trim = true;
}
