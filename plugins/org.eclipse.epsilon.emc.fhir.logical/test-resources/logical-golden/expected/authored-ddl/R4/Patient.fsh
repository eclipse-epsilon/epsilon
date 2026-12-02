Logical: Patient
Id: patient
Title: "Patient (from DDL)"
Description: "Logical model generated from relational table: patient"

* patient_id 1..1 integer "Primary key"
* family_name 1..1 string
* birth_date 0..1 date
* gp_id 0..1 Reference

Mapping: PatientToDdl
Source: Patient
Target: "urn:ddl:schema"
Id: ddl-mapping
Title: "Source DDL Schema"

* patient_id -> "patient.patient_id : INTEGER"
* family_name -> "patient.family_name : VARCHAR(100)"
* birth_date -> "patient.birth_date : DATE"
* gp_id -> "patient.gp_id : INTEGER"
