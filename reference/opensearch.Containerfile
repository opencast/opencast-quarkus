# Same as opencast/docs/scripts/devel-dependency-containers/opensearch.Containerfile (copied so the reference is self-contained)
FROM opensearchproject/opensearch:3
RUN bin/opensearch-plugin install analysis-icu
