import http from './http'

export const listFoods = (params) => http.get('/foods', { params })
export const createFood = (data) => http.post('/foods', data)
export const getDietSummary = (date) => http.get('/diets/summary', { params: { date } })
export const addDiet = (data) => http.post('/diets', data)
export const deleteDiet = (id) => http.delete(`/diets/${id}`)
