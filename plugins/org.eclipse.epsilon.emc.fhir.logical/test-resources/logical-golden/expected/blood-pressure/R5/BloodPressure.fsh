Logical: BloodPressure
Id: bloodPressure
Title: "Blood Pressure Logical Model"
Description: "A logical model for blood pressure measurement"

* systolic 1..1 Quantity "Systolic"
* diastolic 1..1 Quantity "Diastolic"
* position 0..1 CodeableConcept "Position"
* position from http://example.org/ValueSet/body-position (required)
* device 0..1 BackboneElement "Device"
* device.type 1..1 string "Device type"
* device.serial 0..1 string "Serial number"

Mapping: BloodPressureToFhir
Source: BloodPressure
Target: "http://hl7.org/fhir"
Id: fhir-mapping
Title: "FHIR Resource Mapping"

* systolic -> "Observation.component.valueQuantity"
* diastolic -> "Observation.component.valueQuantity"
