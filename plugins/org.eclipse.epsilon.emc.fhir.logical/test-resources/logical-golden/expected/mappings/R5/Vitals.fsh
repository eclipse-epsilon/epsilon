Logical: Vitals
Id: vitals
Title: "Vitals with several mapping identities"
Description: "Two declared identities, one used identity that is not declared"

* pulse 1..1 integer "Pulse"
* temp 0..1 decimal "Temperature"

Mapping: VitalsToFhir
Source: Vitals
Target: "http://hl7.org/fhir"
Id: fhir-mapping
Title: "FHIR Resource Mapping"

* Vitals -> "Observation"
* pulse -> "Observation.valueInteger"

Mapping: VitalsToDdl
Source: Vitals
Target: "urn:ddl:schema"
Id: ddl-mapping
Title: "Source DDL Schema"

* pulse -> "vitals.pulse : INTEGER"
* temp -> "vitals.temp : DECIMAL"
