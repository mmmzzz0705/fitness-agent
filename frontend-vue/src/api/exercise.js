import http from './http'

export const listExercises = (params) => http.get('/exercises', { params })
export const getPicker = (keyword) => http.get('/exercises/picker', { params: { keyword: keyword || undefined } })
export const getExercise = (id) => http.get(`/exercises/${id}`)
export const getAlternatives = (id, limit = 12) => http.get(`/exercises/${id}/alternatives`, { params: { limit } })
export const createExercise = (data) => http.post('/exercises', data)
