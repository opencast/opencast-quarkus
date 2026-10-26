package org.opencastproject.serviceregistry.tmp;

/** TEMPORARY copy of {@code Job.Status} in {@code common}; ordinals are persisted. */
public enum JobStatus {
  QUEUED, PAUSED, RUNNING, FINISHED, FAILED, DELETED, INSTANTIATED, DISPATCHING, RESTART, CANCELLED, WAITING
}
