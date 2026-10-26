package org.opencastproject.serviceregistry.impl.jpa;

import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.NamedQueries;
import jakarta.persistence.NamedQuery;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Incident recorded for a job. TEMPORARY: {@code parameters} and {@code details} are kept as the JSON strings of the
 * old mapping; the (de)serialisation helpers of the old class need {@code Jsons} from {@code common}.
 */
@Entity(name = "Incident")
@Access(AccessType.FIELD)
@Table(name = "oc_incident", indexes = {
    @Index(name = "IX_oc_incident_jobid", columnList = ("jobid")),
    @Index(name = "IX_oc_incident_severity", columnList = ("severity")) })
@NamedQueries({@NamedQuery(name = "Incident.findByJobId",
                           query = "select a from Incident a where a.jobId = :jobId")})
public class IncidentDto {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "oc_incident_seq")
  @SequenceGenerator(name = "oc_incident_seq", sequenceName = "oc_incident_seq", allocationSize = 50)
  @Column(name = "id")
  private Long id;

  @Column(name = "jobid")
  private Long jobId;

  @Column(name = "created")
  private Instant timestamp;

  @Column(name = "code")
  private String code;

  @Column(name = "severity")
  private Integer severity;

  @Column(name = "parameters", length = 65535)
  private String parameters;

  @Column(name = "details", length = 65535)
  private String details;

  public static IncidentDto mk(Long jobId, Instant timestamp, String code, int severity, String parametersJson,
      String detailsJson) {
    var dto = new IncidentDto();
    dto.jobId = jobId;
    dto.timestamp = timestamp;
    dto.code = code;
    dto.severity = severity;
    dto.parameters = parametersJson;
    dto.details = detailsJson;
    return dto;
  }

  public Long getId() {
    return id;
  }

  public long getJobId() {
    return jobId;
  }

  public Instant getTimestamp() {
    return timestamp;
  }

  public int getSeverity() {
    return severity;
  }

  public String getCode() {
    return code;
  }

  public String getParameters() {
    return parameters;
  }

  public String getDetails() {
    return details;
  }
}
