package org.opencastproject.serviceregistry.impl.jpa;

import static org.opencastproject.db.Queries.namedQuery;
import static org.opencastproject.util.Jsons.obj;
import static org.opencastproject.util.Jsons.p;
import static org.opencastproject.util.data.Tuple.tuple;

import org.opencastproject.job.api.Incident.Severity;
import org.opencastproject.util.JsonObj;
import org.opencastproject.util.JsonVal;
import org.opencastproject.util.Jsons.Prop;
import org.opencastproject.util.data.Tuple;

import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import org.apache.commons.lang3.tuple.Pair;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.NamedQueries;
import jakarta.persistence.NamedQuery;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Incident recorded for a job. {@code parameters} and {@code details} are kept as the JSON strings of the old
 * mapping.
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

  public static Function<EntityManager, List<IncidentDto>> findByJobIdQuery(long jobId) {
    return namedQuery.findAll("Incident.findByJobId", IncidentDto.class, Pair.of("jobId", jobId));
  }

  /** Constructor for the incident service: the parameters and details are stored as JSON objects. */
  public static IncidentDto mk(Long jobId, Instant timestamp, String code, Severity severity,
      Map<String, String> parameters, List<Tuple<String, String>> details) {
    List<Prop> props = new ArrayList<>();
    for (Map.Entry<String, String> entry : parameters.entrySet()) {
      props.add(p(entry.getKey(), entry.getValue()));
    }
    String parametersJson = obj(props.toArray(new Prop[0])).toJson();

    props = new ArrayList<>();
    for (Tuple<String, String> t : details) {
      props.add(p(t.getA(), t.getB()));
    }
    String detailsJson = obj(props.toArray(new Prop[0])).toJson();
    return mk(jobId, timestamp, code, severity.ordinal(), parametersJson, detailsJson);
  }

  public Long getId() {
    return id;
  }

  /** @see org.opencastproject.job.api.Incident#getSeverity() */
  public Severity getSeverityEnum() {
    return Severity.values()[severity];
  }

  /** @see org.opencastproject.job.api.Incident#getDetails() */
  public List<Tuple<String, String>> getTechnicalInformation() {
    final List<Tuple<String, String>> list = new ArrayList<>();
    JsonObj json = JsonObj.jsonObj(details);
    for (Object k : json.keySet()) {
      String title = JsonVal.asString(k);
      list.add(tuple(title, JsonVal.asString(json.val(title).get())));
    }
    return list;
  }

  /** @see org.opencastproject.job.api.Incident#getDescriptionParameters() */
  public Map<String, String> getParameterMap() {
    Map<String, String> param = new HashMap<>();
    JsonObj json = JsonObj.jsonObj(parameters);
    for (Object k : json.keySet()) {
      String key = JsonVal.asString(k);
      param.put(key, JsonVal.asString(json.val(key).get()));
    }
    return param;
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
