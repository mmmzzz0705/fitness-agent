import http from './http'

export const listMetrics = (params) => http.get('/metrics', { params })
export const saveMetric = (data) => http.post('/metrics', data)
