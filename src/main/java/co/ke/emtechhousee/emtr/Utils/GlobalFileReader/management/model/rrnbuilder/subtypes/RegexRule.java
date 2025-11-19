package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.subtypes;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferenceRule;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import lombok.Getter;
import lombok.Setter;

@Entity
@DiscriminatorValue("regex")
@Getter
@Setter
public class RegexRule extends ReferenceRule {
    @Column(name = "col_index", nullable = false)
    private Integer colIndex;

    @Column(nullable = false)
    private String regex;

    private String flags;

    @Column(name = "capture_group")
    private Integer group = 1; // default first capture group
}
