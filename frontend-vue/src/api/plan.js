import http from './http'

export const listPlans = () => http.get('/plans')
export const createPlan = (data) => http.post('/plans', data)
export const getPlan = (id) => http.get(`/plans/${id}`)
export const updatePlan = (id, data) => http.put(`/plans/${id}`, data)
export const activatePlan = (id) => http.post(`/plans/${id}/activate`)
export const deletePlan = (id) => http.delete(`/plans/${id}`)
