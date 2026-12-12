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

export const fleetName = (id) => FLEETS.find((f) => f.id === id)?.fleetName ?? 'Unknown hospital';
