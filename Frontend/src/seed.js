// Demo data that mirrors docker/init.sql. There is no login endpoint yet,
// so the UI lets you pick one of the seeded accounts instead (see US02).

export const FLEETS = [
  { id: '11111111-1111-1111-1111-111111111111', fleetName: 'Hospital Central de Aveiro', pickup: 'Farmácia Hospitalar Central Aveiro' },
  { id: '22222222-2222-2222-2222-222222222222', fleetName: 'Hospital Universitário de Coimbra', pickup: 'Farmácia Geral HUC Coimbra' },
];

export const PERSONAS = [
  { id: 'eeeeeeee-eeee-eeee-eeee-eeeeeeeeeee1', role: 'END_USER', name: 'Maria Silva', address: 'Rua da Boavista 12, Aveiro', fleetId: FLEETS[0].id },
  { id: 'eeeeeeee-eeee-eeee-eeee-eeeeeeeeeee3', role: 'END_USER', name: 'Ana Pereira', address: 'Rua de São Martinho 88, Coimbra', fleetId: FLEETS[1].id },
  { id: 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb', role: 'SYSTEM_ADMIN', name: 'System Admin Aveiro', fleetId: FLEETS[0].id },
  { id: 'cccccccc-cccc-cccc-cccc-cccccccccccc', role: 'SYSTEM_ADMIN', name: 'System Admin Coimbra', fleetId: FLEETS[1].id },
  { id: 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', role: 'PLATFORM_ADMIN', name: 'Platform Admin' },
];

export const ROLE_LABEL = {
  END_USER: 'Patient',
  SYSTEM_ADMIN: 'Hospital admin',
  PLATFORM_ADMIN: 'Platform admin',
};

// Medicine catalogue (from the seeded items table).
export const CATALOGUE = [
  { name: 'Insulina Glargina 100 UI/ml', value: 35.5, iva: 6, weight: 0.15, isTempSensitive: true, temp: 4 },
  { name: 'Insulina Asparte Caneta', value: 42.0, iva: 6, weight: 0.2, isTempSensitive: true, temp: 4 },
  { name: 'Vacina Antigripal Tetravalente', value: 16.5, iva: 6, weight: 0.1, isTempSensitive: true, temp: 5 },
  { name: 'Ibuprofeno 400 mg (20 comp)', value: 4.5, iva: 6, weight: 0.08, isTempSensitive: false },
  { name: 'Paracetamol 500 mg (20 comp)', value: 3.2, iva: 6, weight: 0.07, isTempSensitive: false },
  { name: 'Amoxicilina 500 mg (16 cáps)', value: 6.8, iva: 6, weight: 0.1, isTempSensitive: false },
  { name: 'Omeprazol 20 mg (28 cáps)', value: 5.1, iva: 6, weight: 0.06, isTempSensitive: false },
  { name: 'Soro Fisiológico 0.9% 500ml', value: 1.95, iva: 6, weight: 0.52, isTempSensitive: false },
  { name: 'Termômetro Digital Clínico', value: 9.9, iva: 23, weight: 0.08, isTempSensitive: false },
  { name: 'Antialérgico Cetirizina 10mg', value: 6.1, iva: 6, weight: 0.05, isTempSensitive: false },
];

export const fleetName = (id) => FLEETS.find((f) => f.id === id)?.fleetName ?? 'Unknown hospital';
