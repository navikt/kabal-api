UPDATE klage.task_list_merkantil
SET reason = 'Mottaker er død, velg en annen mottaker.'
WHERE reason LIKE 'Mottaker _% er død, velg en annen mottaker.';

UPDATE klage.task_list_merkantil
SET reason = 'Mottaker mangler adresse i input og i PDL.'
WHERE reason LIKE 'Mottaker _% mangler adresse i input og i PDL.';
