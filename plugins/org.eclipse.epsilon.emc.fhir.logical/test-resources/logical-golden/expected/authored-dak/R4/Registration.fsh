Logical: Registration
Id: registration
Title: "Registration Data Dictionary"
Description: "Logical model for the Registration activity."

* sex 1..1 CodeableConcept "Sex"
* sex from http://example.org/ValueSet/sex (required)
* language 0..* CodeableConcept "Language"
* language from http://example.org/ValueSet/language (preferred)
* contact 0..* BackboneElement "Contact"
* contact.phone 0..1 string "Phone"

Mapping: RegistrationToFhir
Source: Registration
Target: "http://hl7.org/fhir"
Id: fhir-mapping
Title: "FHIR Resource Mapping"

* sex -> "Patient.gender"
* phone -> "Patient.contact.telecom"
