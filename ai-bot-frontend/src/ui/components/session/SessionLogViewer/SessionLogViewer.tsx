import { Box, Chip, List, ListItem, ListItemText, Typography } from '@mui/material';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import CancelIcon from '@mui/icons-material/Cancel';
import type { BotActionLogResponse } from '../../../../api/types/session.ts';

interface SessionLogViewerProps {
    logs: BotActionLogResponse[];
}

/**
 * TODO(student): Render the agentic-loop trace: one row per action with its
 * type, details, success indicator and timestamp — the live view of what
 * your bot is doing during a session.
 */
const SessionLogViewer = ({ logs }: SessionLogViewerProps) => {
    if (logs.length === 0) {
        return <Typography color='text.secondary'>No bot actions logged yet.</Typography>;
    }

    return (
        <List dense>
            {logs.map((log) => (
                <ListItem key={log.id} divider>
                    {log.successful
                        ? <CheckCircleIcon color='success' fontSize='small' sx={{ mr: 1 }}/>
                        : <CancelIcon color='error' fontSize='small' sx={{ mr: 1 }}/>}
                    <ListItemText
                        primary={
                            <Box sx={{ display: 'flex', gap: 1, alignItems: 'center' }}>
                                <Chip label={log.actionType} size='small'/>
                                <Typography variant='body2'>{log.details}</Typography>
                            </Box>
                        }
                        secondary={new Date(log.occurredAt).toLocaleString()}
                    />
                </ListItem>
            ))}
        </List>
    );
};

export default SessionLogViewer;