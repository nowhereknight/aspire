# ASPIRE
## Editable architecture diagrams · 21 December 2026

Open a .drawio file in diagrams.net using File → Open From → Device, or use the desktop editor. Choose a page from the tabs along the bottom. Double-click a label to edit it. Select a shape to move it or drag the end of a connector to reconnect it. Keep the .drawio file as the editable master. Export a PDF from the editor when a read-only copy is needed.

Start with **00-Shared-system-map.drawio**. Both apps can update employee details. Access grants belong to a particular application. Changes to active status can affect access in both systems.

## Reading the diagrams

- Arrows follow a process or data flow. Adjacent cards without arrows describe alternatives, roles or groups. In a sequence diagram, read from top to bottom. Dashed arrows are responses.
- The amber cards in the executive overview highlight optional features and open decisions. The amber strip on a workflow page highlights a business rule.
- Workflow pages show common paths. They do not enumerate every exception, permission or possible transition. Roles describe participation, including people who supply information without signing in.
- In the data appendix, each page represents one table. An asterisk identifies a primary-key column. A question mark marks a nullable field. Each arrow maps a local field to a referenced column. A composite constraint may occupy several rows. The numbered SQL scripts define types, constraints, indexes and views.
- Source names in the footers are relative to the corresponding project. Deployment diagrams describe the intended hosting configuration. Production readiness and live settings require IT confirmation.

| Editable file in each folder | AJIN Connect | ASPIRE |
|---|---:|---:|
| 01-Executive.drawio | 4 pages | 4 pages |
| 02-Architecture.drawio | 7 pages | 7 pages |
| 03-Workflows.drawio | 12 pages | 13 pages |
| 04-Data-relationships.drawio | 78 tables | 54 tables |

Both appendices include hr_common.employee and hr_common.employee_role. The table diagrams were derived from isolated H2 databases in MySQL mode using each project's numbered scripts. They contain schema information only. The snapshot does not read production records or update automatically.

## Maintaining these diagrams

Use this project's numbered Draw.io files as the editable originals. When an update is requested, compare the affected pages with the current Java code, web routes, project notes and numbered SQL scripts. Preserve manual edits, filenames and page order where possible. Refresh the index, date and page counts after changes.

Keep 00-Shared-system-map.drawio identical in both projects. Check both sets when shared employee data or access rules change. Rebuild the affected project ZIP in docs and the combined Both-Architecture.zip in AJIN Connect/docs from the current editable files. Check that the archives open and include the updated pages.

The AJIN Connect originals are in the sibling Ajin Connect project under docs/architecture/AJIN-Connect.

## ASPIRE

### 01-Executive.drawio

1. Who uses ASPIRE?
2. Production capabilities
3. Information sources and outputs
4. Rollout decisions

### 02-Architecture.drawio

1. Deployment target
2. Application components
3. Shared identity and local ownership
4. Authentication and scope
5. Sequence of a certification decision
6. Certification states
7. Scheduled inputs and failure handling

### 03-Workflows.drawio

1. Plant structure and scope
2. People and punch imports
3. Attendance and daily roster
4. Coverage and qualification risk
5. Section certification • ILUO
6. Station training requirements
7. Shift planning and overtime
8. Drivers and line support
9. Shift evaluation and follow-up
10. Warnings • service and history
11. New hires • first 90 days
12. Quality defects and acknowledgments
13. Reporting and audit

### 04-Data-relationships.drawio

1. employee
2. employee_role
3. adp_import
4. app_setting
5. area
6. area_supervisor
7. aspire_employee
8. attendance_mark
9. audit_log
10. certification
11. clock_punch
12. forklift_driver
13. hire_followup
14. hire_training
15. hire_training_attendee
16. hire_training_file
17. layout_image
18. layout_marker
19. layout_spot
20. leader_line
21. line
22. line_driver
23. line_model
24. line_part_video
25. line_run_plan
26. overtime_need
27. overtime_swap
28. planned_absence
29. plant_day_off
30. quality_defect
31. quality_defect_line
32. quality_leader_sign
33. quality_occurrence
34. quality_picture
35. quality_worker_sign
36. remember_token
37. roster_assignment
38. roster_break_run
39. roster_crew_plan
40. roster_day
41. roster_driver
42. roster_stop
43. section
44. shift
45. shift_break
46. shift_evaluation
47. signature
48. skill_level
49. station
50. station_training
51. training
52. training_cert
53. void_reason
54. warning
