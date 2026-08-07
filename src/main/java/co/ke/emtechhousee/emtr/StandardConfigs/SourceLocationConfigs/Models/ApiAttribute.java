package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.AttributeType;
import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "api_attribute")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiAttribute {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attribute_name", nullable = false, length = 255)
    private String attributeName;

    @Column(name = "attribute_value", nullable = false, length = 500)
    private String attributeValue;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 50)
    private AttributeType type;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_location_id", nullable = false)
    @JsonBackReference
    private SourceLocation sourceLocation;
}