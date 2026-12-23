import http from './http'

export const listExercises = (params) => http.get('/exercises', { params })
export const getPicker = (keyword) => http.get('/exercises/picker', { params: { keyword: keyword || undefined } })
export const getExercise = (id) => http.get(`/exercises/${id}`)
export const createExercise = (data) => http.post('/exercises', data)
