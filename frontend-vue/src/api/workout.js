import http from './http'

export const createWorkout = (data) => http.post('/workouts', data)
export const createWorkoutFromPlan = (data) => http.post('/workouts/from-plan', data)
export const listWorkouts = (params) => http.get('/workouts', { params })
export const getWorkout = (id) => http.get(`/workouts/${id}`)
export const getLastSets = (exerciseIds) => http.get('/workouts/last-sets', { params: { exerciseIds: exerciseIds.join(',') } })
export const updateWorkout = (id, data) => http.put(`/workouts/${id}`, data)
export const finishWorkout = (id) => http.post(`/workouts/${id}/finish`)
export const deleteWorkout = (id) => http.delete(`/workouts/${id}`)
export const addSet = (id, data) => http.post(`/workouts/${id}/sets`, data)
export const updateSet = (id, setId, data) => http.put(`/workouts/${id}/sets/${setId}`, data)
export const deleteSet = (id, setId) => http.delete(`/workouts/${id}/sets/${setId}`)
