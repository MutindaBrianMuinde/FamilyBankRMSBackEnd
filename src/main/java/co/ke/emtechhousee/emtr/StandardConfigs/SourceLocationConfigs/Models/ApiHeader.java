package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "api_header")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiHeader {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "header_name", nullable = false, length = 255)
    private String headerName;

    @Column(name = "header_value", nullable = false, length = 500)
    private String headerValue;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_location_id", nullable = false)
    @JsonBackReference
    private SourceLocation sourceLocation;
}