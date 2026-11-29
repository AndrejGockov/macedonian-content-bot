import { Box, Chip, Typography } from '@mui/material';
import { useParams } from 'react-router';
import useSessionDetails from '../../../../hooks/useSessionDetails.ts';
import SessionLogViewer from '../../../components/session/SessionLogViewer/SessionLogViewer.tsx';

/**
 * TODO(student): Show one session in detail: its targets, timestamps and the
 * live agentic-loop trace (SessionLogViewer + useSessionDetails).
 */
const statusColor = {
    CREATED: 'default',
    RUNNING: 'info',
    PAUSED: 'warning',
    COMPLETED: 'success',
    FAILED: 'error'
} as const;

const SessionDetailsPage = () => {
    const { id } = useParams<{ id: string }>();
    const { session, logs } = useSessionDetails(id!);

    return (
        <Box>
            <Typography variant='h5' gutterBottom>
                Session {session ? `#${id} — ${session.socialNetwork}` : `#${id}`}
            </Typography>
            {session && (
                <Box sx={{ mb: 2, display: 'flex', gap: 1, alignItems: 'center' }}>
                    <Chip label={session.status} color={statusColor[session.status]}/>
                    <Typography color='text.secondary'>{session.description}</Typography>
                </Box>
            )}
            <Typography variant='subtitle1' gutterBottom>Agentic loop trace</Typography>
            <SessionLogViewer logs={logs}/>
        </Box>
    );
};

export default SessionDetailsPage;