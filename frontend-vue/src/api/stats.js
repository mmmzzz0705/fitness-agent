import http from './http'

export const getOverview = (range = '30d') => http.get('/stats/overview', { params: { range } })
export const getVolume = (range = '30d') => http.get('/stats/volume', { params: { range } })
export const getMuscleDistribution = (range = '30d') => http.get('/stats/muscle-distribution', { params: { range } })
export const getPr = () => http.get('/stats/pr')
export const getExerciseHistory = (exerciseId) => http.get('/stats/exercise-history', { params: { exerciseId } })
