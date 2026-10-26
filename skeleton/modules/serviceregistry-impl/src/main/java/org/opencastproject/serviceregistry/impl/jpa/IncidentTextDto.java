package org.opencastproject.serviceregistry.impl.jpa;

import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.NamedQueries;
import jakarta.persistence.NamedQuery;
import jakarta.persistence.Table;

/** Localisable incident text, keyed by incident code. */
@Entity(name = "IncidentText")
@Access(AccessType.FIELD)
@Table(name = "oc_incident_text")
@NamedQueries({@NamedQuery(name = "IncidentText.findAll", query = "select a from IncidentText a")})
public class IncidentTextDto {

  @Id
  @Column(name = "id", length = 128)
  private String id;

  @Column(name = "text", nullable = false, length = 2038)
  private String text;

  public String getId() {
    return id;
  }

  public String getText() {
    return text;
  }

  public static IncidentTextDto mk(String id, String text) {
    final var dto = new IncidentTextDto();
    dto.id = id;
    dto.text = text;
    return dto;
  }
}
