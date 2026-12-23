-- =====================================================================
-- Translations of what the administrator types: the name, description and place of a service, and the
-- name and description of a department, in Arabic and in English. Empty = the French text is shown.
-- The French columns (name, description, location) stay the reference. Run once, after departments.sql.
-- =====================================================================
ALTER TABLE services
    ADD COLUMN name_ar        VARCHAR(100) NULL,
    ADD COLUMN name_en        VARCHAR(100) NULL,
    ADD COLUMN description_ar VARCHAR(255) NULL,
    ADD COLUMN description_en VARCHAR(255) NULL,
    ADD COLUMN location_ar    VARCHAR(150) NULL,
    ADD COLUMN location_en    VARCHAR(150) NULL;

ALTER TABLE departments
    ADD COLUMN name_ar        VARCHAR(100) NULL,
    ADD COLUMN name_en        VARCHAR(100) NULL,
    ADD COLUMN description_ar VARCHAR(255) NULL,
    ADD COLUMN description_en VARCHAR(255) NULL;

-- the demo services and departments: their translations
UPDATE services SET name_ar = 'الشؤون البيداغوجية', name_en = 'Registrar''s office', description_ar = 'التسجيلات والشهادات ومتابعة ملفك الطلابي.', description_en = 'Registration, certificates and follow-up of your student file.', location_ar = 'جامعة USTO-MB · بئر الجير، وهران', location_en = 'USTO-MB · Bir El Djir, Oran' WHERE name = 'Scolarité';
UPDATE services SET name_ar = 'التوجيه والإدماج المهني', name_en = 'Guidance & careers', description_ar = 'المسار الدراسي وإعادة التوجيه والمشروع المهني.', description_en = 'Study paths, changing programme and career plans.', location_ar = 'جامعة USTO-MB · بئر الجير، وهران', location_en = 'USTO-MB · Bir El Djir, Oran' WHERE name = 'Orientation & insertion';
UPDATE services SET name_ar = 'الحياة الطلابية', name_en = 'Student life', description_ar = 'المنح والإيواء والجمعيات والمساعدات اليومية.', description_en = 'Grants, housing, clubs and everyday help.', location_ar = 'جامعة USTO-MB · بئر الجير، وهران', location_en = 'USTO-MB · Bir El Djir, Oran' WHERE name = 'Vie étudiante';
UPDATE services SET name_ar = 'العلاقات الدولية', name_en = 'International relations', description_ar = 'التنقل وتبادلات إيراسموس+ والمرافقة قبل السفر.', description_en = 'Mobility, Erasmus+ exchanges and help before you leave.', location_ar = 'جامعة USTO-MB · بئر الجير، وهران', location_en = 'USTO-MB · Bir El Djir, Oran' WHERE name = 'Relations internationales';
UPDATE services SET name_ar = 'التربصات ومشاريع التخرج – الإعلام الآلي', name_en = 'Internships & final projects – Computer science', description_ar = 'اتفاقيات التربص والتأطير ومناقشة مشاريع التخرج.', description_en = 'Internship agreements, supervision and final project defences.', location_ar = 'كلية الرياضيات والإعلام الآلي · الجناح A، USTO-MB', location_en = 'Faculty of mathematics and computer science · Block A, USTO-MB' WHERE name = 'Stages et PFE – Informatique';
UPDATE services SET name_ar = 'مخابر الإعلام الآلي', name_en = 'Computer labs', description_ar = 'الوصول إلى قاعات الحواسيب والحسابات وبرمجيات الأعمال التطبيقية.', description_en = 'Access to computer rooms, accounts and lab software.', location_ar = 'كلية الرياضيات والإعلام الآلي · الجناح A، USTO-MB', location_en = 'Faculty of mathematics and computer science · Block A, USTO-MB' WHERE name = 'Laboratoires informatiques';
UPDATE services SET name_ar = 'الشؤون البيداغوجية – الهندسة المدنية', name_en = 'Registrar''s office – Civil engineering', description_ar = 'تسجيلات القسم وشهاداته وكشوف النقاط.', description_en = 'Registration, certificates and transcripts of the department.', location_ar = 'كلية الهندسة المعمارية والهندسة المدنية · الجناح C، USTO-MB', location_en = 'Faculty of architecture and civil engineering · Block C, USTO-MB' WHERE name = 'Scolarité – Génie civil';
UPDATE services SET name_ar = 'التربصات ومشاريع التخرج – الهندسة المدنية', name_en = 'Internships & final projects – Civil engineering', description_ar = 'تربصات القسم في المؤسسات ومشاريع التخرج.', description_en = 'Company internships and final projects of the department.', location_ar = 'كلية الهندسة المعمارية والهندسة المدنية · الجناح C، USTO-MB', location_en = 'Faculty of architecture and civil engineering · Block C, USTO-MB' WHERE name = 'Stages et PFE – Génie civil';
UPDATE services SET name_ar = 'مكتب الامتحانات – الهندسة المدنية', name_en = 'Exams office – Civil engineering', description_ar = 'رزنامة الامتحانات والاطلاع على أوراق الإجابة والطعون.', description_en = 'Exam timetable, viewing your papers and appeals.', location_ar = 'كلية الهندسة المعمارية والهندسة المدنية · الجناح C، USTO-MB', location_en = 'Faculty of architecture and civil engineering · Block C, USTO-MB' WHERE name = 'Bureau des examens – Génie civil';
UPDATE services SET name_ar = 'الشؤون البيداغوجية – الإلكترونيك', name_en = 'Registrar''s office – Electronics', description_ar = 'تسجيلات القسم وشهاداته وكشوف النقاط.', description_en = 'Registration, certificates and transcripts of the department.', location_ar = 'كلية الهندسة الكهربائية · الجناح E، USTO-MB', location_en = 'Faculty of electrical engineering · Block E, USTO-MB' WHERE name = 'Scolarité – Électronique';
UPDATE services SET name_ar = 'التربصات ومشاريع التخرج – الإلكترونيك', name_en = 'Internships & final projects – Electronics', description_ar = 'تربصات القسم في المؤسسات ومشاريع التخرج.', description_en = 'Company internships and final projects of the department.', location_ar = 'كلية الهندسة الكهربائية · الجناح E، USTO-MB', location_en = 'Faculty of electrical engineering · Block E, USTO-MB' WHERE name = 'Stages et PFE – Électronique';
UPDATE services SET name_ar = 'مكتب الامتحانات – الإلكترونيك', name_en = 'Exams office – Electronics', description_ar = 'رزنامة الامتحانات والاطلاع على أوراق الإجابة والطعون.', description_en = 'Exam timetable, viewing your papers and appeals.', location_ar = 'كلية الهندسة الكهربائية · الجناح E، USTO-MB', location_en = 'Faculty of electrical engineering · Block E, USTO-MB' WHERE name = 'Bureau des examens – Électronique';
UPDATE departments SET name_ar = 'قسم الإعلام الآلي', name_en = 'Computer science department', description_ar = 'كلية الرياضيات والإعلام الآلي', description_en = 'Faculty of mathematics and computer science' WHERE name = 'Département d''informatique';
UPDATE departments SET name_ar = 'قسم الهندسة المدنية', name_en = 'Civil engineering department', description_ar = 'كلية الهندسة المعمارية والهندسة المدنية', description_en = 'Faculty of architecture and civil engineering' WHERE name = 'Département de génie civil';
UPDATE departments SET name_ar = 'قسم الإلكترونيك', name_en = 'Electronics department', description_ar = 'كلية الهندسة الكهربائية', description_en = 'Faculty of electrical engineering' WHERE name = 'Département d''électronique';
